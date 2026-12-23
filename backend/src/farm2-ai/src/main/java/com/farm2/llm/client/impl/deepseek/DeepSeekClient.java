package com.farm2.llm.client.impl.deepseek;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.farm2.llm.client.CancellationToken;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;

import java.io.BufferedReader;
import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;


/**
 * 生产级 DeepSeek Reasoner 流式客户端
 * 支持实时输出思维链 (reasoning_content) 和最终回答 (content)
 */
@Slf4j
public class DeepSeekClient implements AutoCloseable {
    private final OkHttpClient client;
    private final ObjectMapper mapper;
    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final Executor callbackExecutor;
    private final boolean autoCloseClient;

    private DeepSeekClient(Builder builder) {
        this.apiKey = builder.apiKey;
        this.baseUrl = builder.baseUrl;
        this.model = builder.model;
        this.callbackExecutor = builder.callbackExecutor;
        this.autoCloseClient = builder.autoCloseClient;
        this.mapper = builder.mapper != null ? builder.mapper : createDefaultObjectMapper();

        // 配置 OkHttpClient
        OkHttpClient.Builder clientBuilder = new OkHttpClient.Builder()
                .connectTimeout(builder.connectTimeout)
                .readTimeout(builder.readTimeout)
                .writeTimeout(builder.writeTimeout);

        if (builder.retryOnConnectionFailure) {
            clientBuilder.retryOnConnectionFailure(true);
        }

        this.client = builder.client != null ? builder.client : clientBuilder.build();
    }

    private ObjectMapper createDefaultObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        // 可以在这里配置 ObjectMapper
        return mapper;
    }

    /**
     * 执行回调方法，确保在正确的线程上执行
     */
    private void executeCallback(Runnable runnable) {
        if (callbackExecutor != null) {
            callbackExecutor.execute(runnable);
        } else {
            runnable.run();
        }
    }

    /**
     * 发起流式聊天请求
     *
     * @param messages 请求消息列表
     * @param handler  回调处理器
     */
    public void chat(List<Map<String, String>> messages, DeepSeekMsgHandler handler) {
        chat(messages, null, handler, CancellationToken.NONE);
    }


    public void chatSync(List<Map<String, String>> messages, DeepSeekMsgHandler handler) {
        chatSync(messages, handler, CancellationToken.NONE);
    }

    /**
     * 同步流式聊天（支持取消）：通过 {@code token} 主动关闭到模型的 OkHttp 调用，
     * 避免取消后模型仍在服务端生成、浪费 token。
     */
    public void chatSync(List<Map<String, String>> messages, DeepSeekMsgHandler handler,
                         CancellationToken token) {
        CountDownLatch latch = new CountDownLatch(1);
        chat(messages, null, new DeepSeekMsgHandler() {
            @Override
            public void onReasoningContent(String s) {
                handler.onReasoningContent(s);
            }

            @Override
            public void onContent(String s) {
                handler.onContent(s);
            }

            @Override
            public void onComplete(String r, String c) {
                handler.onComplete(r, c);
                latch.countDown();
            }

            @Override
            public void onError(Throwable error) {
                handler.onError(error);
                latch.countDown();
            }
        }, token);
        try {
            latch.await(120, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    /**
     * 发起流式聊天请求（带参数）
     *
     * @param messages 请求消息列表
     * @param params   额外参数
     * @param handler  回调处理器
     */
    public void chat(List<Map<String, String>> messages, Map<String, Object> params,
                     DeepSeekMsgHandler handler) {
        chat(messages, params, handler, CancellationToken.NONE);
    }

    /**
     * 发起流式聊天请求（带参数，支持取消）。
     *
     * <p>取消机制：把 OkHttp {@link Call#cancel()} 注册到 token.onCancel；读循环每行检查 token，
     * 命中即主动 break，不再回调 onComplete/onError（取消是正常路径，由上层识别）。
     */
    public void chat(List<Map<String, String>> messages, Map<String, Object> params,
                     DeepSeekMsgHandler handler, CancellationToken token) {
        final CancellationToken ct = token != null ? token : CancellationToken.NONE;
        Request request;
        try {
            request = buildRequest(messages, params);
        } catch (Exception e) {
            executeCallback(() -> handler.onError(e));
            return;
        }

        Call call = client.newCall(request);
        // 用户点停止时主动关闭到模型的连接，真正停止服务端生成
        ct.onCancel(() -> call.cancel());

        call.enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                if (ct.isCancelled()) {
                    // 取消导致的连接中断是正常路径，不当作错误回调
                    executeCallback(() -> handler.onComplete("", ""));
                    return;
                }
                executeCallback(() -> handler.onError(e));
            }

            @Override
            public void onResponse(Call call, Response response) {
                // 使用 try-with-resources 确保 Response 被正确关闭
                try (Response responseToClose = response) {
                    if (!response.isSuccessful()) {
                        try (ResponseBody body = response.body()) {
                            String errorBody = body != null ? body.string() : "";
                            String errorMsg = String.format("请求失败: %d, %s", response.code(), errorBody);
                            executeCallback(() -> handler.onError(new IOException(errorMsg)));
                        }
                        return;
                    }

                    // 检查内容类型是否为事件流
                    String contentType = response.header("Content-Type");
                    if (contentType == null || !contentType.contains("text/event-stream")) {
                        String errorMsg = "无效的响应类型: " + contentType + ", 期望: text/event-stream";
                        executeCallback(() -> handler.onError(new IOException(errorMsg)));
                        return;
                    }

                    StringBuilder reasoningContent = new StringBuilder();
                    StringBuilder content = new StringBuilder();
                    boolean cancelled = false;

                    try (BufferedReader reader = new BufferedReader(response.body().charStream())) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            // 每个 chunk 之间检查取消：命中则停止读取，连接由 try-with-resources 关闭
                            if (ct.isCancelled()) {
                                cancelled = true;
                                break;
                            }
                            // 跳过空行
                            if (line.trim().isEmpty()) continue;

                            // 只处理 data: 开头的行
                            if (line.startsWith("data: ")) {
                                String jsonStr = line.substring(6).trim(); // 剥离 "data: "

                                // [DONE] 表示流结束
                                if (jsonStr.equals("[DONE]")) {
                                    break;
                                }

                                try {
                                    JsonNode node = mapper.readTree(jsonStr);

                                    // 检查错误
                                    if (node.has("error")) {
                                        String errorMsg = node.get("error").toString();
                                        executeCallback(() -> handler.onError(new IOException("API 错误: " + errorMsg)));
                                        return;
                                    }

                                    // 提取 choices[0].delta
                                    JsonNode delta = node.at("/choices/0/delta");
                                    if (delta.isMissingNode() || delta.isNull()) {
                                        continue;
                                    }

                                    // 处理 reasoning_content
                                    if (delta.has("reasoning_content") && !delta.get("reasoning_content").isNull()) {
                                        String text = delta.get("reasoning_content").asText();
                                        reasoningContent.append(text);
                                        executeCallback(() -> handler.onReasoningContent(text));
                                    }

                                    // 处理 content
                                    if (delta.has("content") && !delta.get("content").isNull()) {
                                        String text = delta.get("content").asText();
                                        content.append(text);
                                        executeCallback(() -> handler.onContent(text));
                                    }

                                } catch (JsonProcessingException e) {
                                    log.warn("JSON 解析失败: {}", jsonStr, e);
                                    // 不中断流，继续处理后续数据
                                }
                            }
                        }
                    } catch (Exception e) {
                        if (ct.isCancelled()) {
                            // call.cancel() 会让 readLine 抛 IOException（"Canceled"），属正常取消
                            executeCallback(() -> handler.onComplete("", ""));
                            return;
                        }
                        executeCallback(() -> handler.onError(e));
                        return;
                    }

                    if (cancelled || ct.isCancelled()) {
                        // 主动取消：不回调 onError，按正常结束处理（上层据此识别为停止）
                        executeCallback(() -> handler.onComplete("", ""));
                        return;
                    }

                    // 回调完成
                    executeCallback(() -> handler.onComplete(reasoningContent.toString(), content.toString()));
                } catch (Exception e) {
                    executeCallback(() -> handler.onError(e));
                }
            }
        });
    }

    /**
     * 构建请求
     */
    private Request buildRequest(List<Map<String, String>> messages, Map<String, Object> params)
            throws JsonProcessingException {
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("model", model);
        requestBody.put("messages", messages);
        requestBody.put("stream", true);

        // 添加额外参数
        if (params != null) {
            requestBody.putAll(params);
        }

        String jsonBody = mapper.writeValueAsString(requestBody);

        RequestBody body = RequestBody.create(
                MediaType.get("application/json; charset=utf-8"),
                jsonBody
        );

        return new Request.Builder()
                .url(baseUrl)
                .post(body)
                .addHeader("Authorization", "Bearer " + apiKey)
                .addHeader("Content-Type", "application/json")
                .build();
    }

    @Override
    public void close() throws Exception {
        if (autoCloseClient && client != null) {
            client.dispatcher().executorService().shutdown();
            client.connectionPool().evictAll();
            if (client.cache() != null) {
                client.cache().close();
            }
        }
    }

    // ================== Builder 模式 ==================

    public static class Builder {
        private final String apiKey;
        private String baseUrl = "https://api.deepseek.com/v1/chat/completions";
        private String model = "deepseek-reasoner";
        private OkHttpClient client;
        private ObjectMapper mapper;
        private Executor callbackExecutor;
        private boolean autoCloseClient = true;
        private boolean retryOnConnectionFailure = true;
        private Duration connectTimeout = Duration.ofSeconds(30);
        private Duration readTimeout = Duration.ofSeconds(30);
        private Duration writeTimeout = Duration.ofSeconds(30);

        public Builder(String apiKey) {
            this.apiKey = Objects.requireNonNull(apiKey, "API Key 不能为空");
        }

        public Builder baseUrl(String baseUrl) {
            this.baseUrl = Objects.requireNonNull(baseUrl, "Base URL 不能为空");
            return this;
        }

        public Builder model(String model) {
            this.model = Objects.requireNonNull(model, "Model 不能为空");
            return this;
        }

        public Builder client(OkHttpClient client) {
            this.client = client;
            this.autoCloseClient = false; // 使用外部 client 时不自动关闭
            return this;
        }

        public Builder mapper(ObjectMapper mapper) {
            this.mapper = mapper;
            return this;
        }

        public Builder callbackExecutor(Executor callbackExecutor) {
            this.callbackExecutor = callbackExecutor;
            return this;
        }

        public Builder autoCloseClient(boolean autoCloseClient) {
            this.autoCloseClient = autoCloseClient;
            return this;
        }

        public Builder retryOnConnectionFailure(boolean retryOnConnectionFailure) {
            this.retryOnConnectionFailure = retryOnConnectionFailure;
            return this;
        }

        public Builder connectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout;
            return this;
        }

        public Builder readTimeout(Duration readTimeout) {
            this.readTimeout = readTimeout;
            return this;
        }

        public Builder writeTimeout(Duration writeTimeout) {
            this.writeTimeout = writeTimeout;
            return this;
        }

        public DeepSeekClient build() {
            return new DeepSeekClient(this);
        }
    }

    // ================== 工具方法 ==================

    public static Map<String, String> user(String content) {
        return Map.of("role", "user", "content", content);
    }

    public static Map<String, String> assistant(String content) {
        return Map.of("role", "assistant", "content", content);
    }

    public static Map<String, String> system(String content) {
        return Map.of("role", "system", "content", content);
    }

    public static Map<String, String> toNextRoundMessage(String content) {
        return assistant(content);
    }

    /**
     * 创建带有温度参数的请求
     */
    public static Map<String, Object> withTemperature(double temperature) {
        return Map.of("temperature", temperature);
    }

    /**
     * 创建带有最大令牌数参数的请求
     */
    public static Map<String, Object> withMaxTokens(int maxTokens) {
        return Map.of("max_tokens", maxTokens);
    }

    /**
     * 创建带有top_p参数的请求
     */
    public static Map<String, Object> withTopP(double topP) {
        return Map.of("top_p", topP);
    }

    /**
     * 创建完整参数集的请求
     */
    public static Map<String, Object> withParams(double temperature, int maxTokens, double topP) {
        Map<String, Object> params = new HashMap<>();
        params.put("temperature", temperature);
        params.put("max_tokens", maxTokens);
        params.put("top_p", topP);
        return params;
    }
}