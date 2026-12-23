package com.farm2.llm.client.impl;

import com.farm2.llm.client.CancellationToken;
import com.farm2.llm.client.handle.inter.Farm2LlmMessageHandleInter;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.domainx.LlmSendInfo;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.utils.LLmMsgPrinter;
import org.farm2.llm.utils.LlmClientImplUtils;
import org.farm2.tools.json.FarmJsons;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Ollama 原生 HTTP 图片理解客户端。
 *
 * <p><b>异步语义注意</b>：同 {@link Farm2LlmOllamaClientImpl}——{@code sendMsg} 发起异步请求后立即返回，
 * 流式响应在后台线程回调；同步语义由 {@code AiSyncUtils.sendMsgSync} 的等待循环获得。
 * 取消（CancellationToken）已支持：取消时中断底层 HTTP 请求并强制关闭响应流。
 */
public class Farm2LlmOllamaFileInputClientImpl implements Farm2LlmClientInter {
    private LlmClient paras = null;
    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static final ExecutorService executor = Executors.newCachedThreadPool();
    /** 共享 HttpClient（线程安全且内置连接池，禁止每次调用新建） */
    private static final HttpClient SHARED_CLIENT = HttpClient.newBuilder().executor(executor).build();

    static {
        //注册大模型客户端
        LlmClientImplUtils.registImpl(LlmFuncKeyEnum.IMG_U, "Ollama图片理解", "原生HTTP实现支持ollama图片理解模型", Farm2LlmOllamaFileInputClientImpl.class);
    }

    @Override
    public String getName() {
        return "Ollama_Native_HTTP_Client";
    }

    @Override
    public Map<String, ParamConf> getNeedParams() {
        return Map.of(
                "baseurl", ParamConf.of("http://localhost:11434", true),
                "apikey", ParamConf.optional(),
                "modelkey", ParamConf.required(),
                "tokensize", ParamConf.required()
        );
    }

    @Override
    public void init(LlmClient client) {
        paras = client;
    }

    @Override
    public int getTokenSize() {
        return paras.getTokensize();
    }


    @Override
    public LlmSendInfo sendMsg(AiTextPrompt msg, Farm2LlmMessageHandleInter handle, CancellationToken token) {
        if (paras == null) {
            throw new RuntimeException("当前模型客户端未初始化 paras=null");
        }
        final CancellationToken ct = token != null ? token : CancellationToken.NONE;
        // 保证 onClosed 只回调一次：取消路径与正常完成路径都可能触发
        AtomicBoolean completed = new AtomicBoolean(false);
        // 取消时需要强制关闭响应流以打断 readLine 阻塞
        AtomicReference<InputStream> streamRef = new AtomicReference<>();

        try {
            // 构建请求消息列表
            List<Map<String, Object>> messages = buildMessages(msg);

            if (!msg.getCommandModel().equals(LlmCommandModelEnum.CLIENT_TEST)) {
                LLmMsgPrinter.println(FarmJsons.toFormatJson(messages));
            }

            // 构建请求体
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("model", paras.getModelkey());
            requestBody.put("messages", messages);
            requestBody.put("stream", true);

            // 如果模型支持，启用思考模式（针对 qwen2.5 等模型）
            // 注意：不是所有模型都支持此参数
            if (paras.getThinkable() != null && paras.getThinkable().equals("0")) {
                requestBody.put("think", false);
            }

            String baseUrl = paras.getBaseurl();


            // 确保 baseurl 以 / 结尾
            if (!baseUrl.endsWith("/")) {
                baseUrl += "/";
            }
            String apiUrl = baseUrl + "api/chat";

            // 创建 HTTP 客户端
            HttpClient httpClient = SHARED_CLIENT;

            // 构建 HTTP 请求
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(apiUrl))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(requestBody)))
                    .build();

            // 发送异步流式请求
            CompletableFuture<Void> future = httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream())
                    .thenAccept(response -> {
                        if (response.statusCode() != 200) {
                            if (ct.isCancelled()) {
                                closeQuietly(handle, completed);
                                return;
                            }
                            String errorMsg = "请求失败: " + response.statusCode();
                            try {
                                byte[] errorBytes = response.body().readAllBytes();
                                errorMsg += ", " + new String(errorBytes, StandardCharsets.UTF_8);
                            } catch (IOException e) {
                                // 忽略读取错误体的异常
                            }
                            handle.onError(new RuntimeException(errorMsg), errorMsg);
                            return;
                        }

                        // 处理流式响应
                        try (InputStream inputStream = response.body();
                             BufferedReader reader = new BufferedReader(
                                     new java.io.InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
                            streamRef.set(inputStream);

                            String line;
                            StringBuilder buffer = new StringBuilder();
                            boolean isInReasoning = false; // 跟踪是否在思考内容中

                            while ((line = reader.readLine()) != null) {
                                // 用户点停止：立即中断读取循环，按"正常结束"收尾
                                if (ct.isCancelled()) {
                                    closeQuietly(handle, completed);
                                    return;
                                }
                                if (line.trim().isEmpty()) {
                                    continue;
                                }

                                buffer.append(line);

                                // Ollama 返回的是 JSON 行格式
                                try {
                                    JsonNode jsonNode = objectMapper.readTree(buffer.toString());
                                    buffer.setLength(0); // 清空缓冲区

                                    // 检查是否有 done 字段且为 true
                                    if (jsonNode.has("done") && jsonNode.get("done").asBoolean()) {
                                        // 如果还在思考中，关闭标签
                                        if (isInReasoning) {
                                            handle.onMsg("\n\n</think>");
                                            isInReasoning = false;
                                        }
                                        break;
                                    }

                                    // 提取消息对象
                                    if (jsonNode.has("message")) {
                                        JsonNode messageNode = jsonNode.get("message");

                                        // 1. 先提取深度思考内容（支持 thinking 和 reasoning_content 两种字段）
                                        String thinkingContent = null;
                                        if (messageNode.has("thinking")) {
                                            // Gemma 等模型使用 thinking 字段
                                            thinkingContent = messageNode.get("thinking").asText();
                                        } else if (messageNode.has("reasoning_content")) {
                                            // DeepSeek-R1、QwQ 等模型使用 reasoning_content 字段
                                            thinkingContent = messageNode.get("reasoning_content").asText();
                                        }

                                        // 2. 再提取常规回复内容（content）
                                        String content = null;
                                        if (messageNode.has("content")) {
                                            content = messageNode.get("content").asText();
                                        }

                                        // 处理思考内容
                                        if (thinkingContent != null && !thinkingContent.isEmpty()) {
                                            // 如果是第一次收到思考内容，添加开始标签
                                            if (!isInReasoning) {
                                                handle.onMsg("\n<think>");
                                                isInReasoning = true;
                                            }
                                            handle.onMsg(thinkingContent);
                                        }

                                        // 处理正式内容 - 只有当 content 不为空时才认为思考结束
                                        if (content != null && !content.isEmpty()) {
                                            // 如果之前在思考中，现在收到非空的 content，关闭思考标签
                                            if (isInReasoning) {
                                                handle.onMsg("\n\n</think>");
                                                isInReasoning = false;
                                            }
                                            handle.onMsg(content);
                                        }
                                    }
                                } catch (Exception e) {
                                    // 如果解析失败，可能是数据不完整，继续累积
                                    if (buffer.length() > 10000) {
                                        // 防止缓冲区过大
                                        handle.onError(e, "JSON 解析失败: " + buffer.toString());
                                        return;
                                    }
                                }
                            }

                            // 正常读完整条流：若期间未取消则回调 onClosed（幂等）
                            if (ct.isCancelled()) {
                                closeQuietly(handle, completed);
                                return;
                            }
                            closeQuietly(handle, completed);
                        } catch (IOException e) {
                            if (ct.isCancelled()) {
                                // 取消导致的流关闭（onCancel 主动 close 了输入流）：按正常停止处理
                                closeQuietly(handle, completed);
                                return;
                            }
                            handle.onError(e, e.getMessage());
                        }
                    });

            // 用户点停止：取消底层 HTTP 请求并强制关闭响应流（打断 readLine 阻塞）
            ct.onCancel(() -> {
                future.cancel(true);
                InputStream is = streamRef.get();
                if (is != null) {
                    try {
                        is.close();
                    } catch (IOException ignored) {
                        // 关闭流失败不影响取消流程
                    }
                }
            });

            // 等待请求完成（非阻塞）
            future.exceptionally(throwable -> {
                if (ct.isCancelled()) {
                    closeQuietly(handle, completed);
                    return null;
                }
                handle.onError(throwable, throwable.getMessage());
                return null;
            });

            return new LlmSendInfo(FarmJsons.toFormatJson(messages).length());

        } catch (Exception e) {
            handle.onError(e, e.getMessage());
            throw new RuntimeException("发送消息失败", e);
        }
    }

    /**
     * 取消/正常结束时的统一收尾：幂等地回调一次 {@link Farm2LlmMessageHandleInter#onClosed()}。
     * 取消是"正常终止"而非错误，必须像正常完成一样回调 onClosed——否则直接持有 SseEmitter 的调用方
     * 没有人 complete emitter，连接会挂到超时。
     */
    private static void closeQuietly(Farm2LlmMessageHandleInter handle, AtomicBoolean completed) {
        if (completed.compareAndSet(false, true)) {
            try {
                handle.onClosed();
            } catch (Exception ignored) {
                // 收尾回调失败不影响取消/结束流程
            }
        }
    }

    /**
     * 构建消息列表
     */
    private List<Map<String, Object>> buildMessages(AiTextPrompt msg) {
        List<Map<String, Object>> messages = new ArrayList<>();

        // 添加系统提示
        if (msg.getSysTip() != null && !msg.getSysTip().isEmpty()) {
            Map<String, Object> systemMsg = new HashMap<>();
            systemMsg.put("role", "system");
            systemMsg.put("content", msg.getSysTip());
            messages.add(systemMsg);
        }

        // 添加历史消息
        for (AiMsgDto smsg : msg.getHisMsgs()) {
            // 用户消息
            Map<String, Object> userMsg = new HashMap<>();
            userMsg.put("role", "user");
            userMsg.put("content", smsg.getUserMsg());
            messages.add(userMsg);

            // AI 回复
            Map<String, Object> assistantMsg = new HashMap<>();
            assistantMsg.put("role", "assistant");
            assistantMsg.put("content", smsg.getBackMsg());
            messages.add(assistantMsg);
        }

        // 添加当前消息（支持图片）
        Map<String, Object> currentMsg = new HashMap<>();
        currentMsg.put("role", "user");

        // 如果有图片输入流，将图片转换为 Base64 并添加到 images 数组
        if (msg.getFileInputStream() != null) {
            try {
                String base64Image = convertInputStreamToBase64(msg.getFileInputStream());
                List<String> images = new ArrayList<>();
                images.add(base64Image);
                currentMsg.put("images", images);
            } catch (IOException e) {
                throw new RuntimeException("图片转换失败", e);
            }
        }

        currentMsg.put("content", msg.getMsg());
        messages.add(currentMsg);

        return messages;
    }

    /**
     * 将 InputStream 转换为 Base64 字符串
     *
     * @param inputStream 输入流
     * @return Base64 编码的字符串
     * @throws IOException IO 异常
     */
    private String convertInputStreamToBase64(InputStream inputStream) throws IOException {
        byte[] bytes = inputStream.readAllBytes();
        return Base64.getEncoder().encodeToString(bytes);
    }

}
