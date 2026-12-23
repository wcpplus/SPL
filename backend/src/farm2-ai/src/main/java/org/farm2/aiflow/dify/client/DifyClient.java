package org.farm2.aiflow.dify.client;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.farm2.llm.client.CancellationToken;
import com.farm2.llm.client.exceptions.CancelledException;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.BufferedSource;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.dify.dto.DifyWorkflowResponse;
import org.farm2.aiflow.dify.enums.DifyAppTypeEnum;
import org.farm2.tools.json.FarmJsons;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Dify HTTP 客户端封装。
 * <p>
 * 基于 OkHttp（父 POM 已锁版 3.14.9，farm2-base（原 farm2-tools）的 Farm2HttpUtils 已在用）。仅本类接触 HTTP 层，
 * 节点实现类 {@code FarmAppComponentDifyImpl} 只依赖本类的两个入口 + {@link DifySseEventHandler}。
 * <p>
 * 关键实现要点（详见 docs/requirement/conception/aiflow-dify-node-design.md §6 / §7.7）：
 * <ul>
 *   <li>连接超时固定 10 秒；读取超时使用 {@code timeoutSeconds} 参数（streaming 模式指两个数据包之间的间隔）。</li>
 *   <li>不做重试：Dify 应用可能有副作用（写库、发消息），重试要幂等性保证，本期不做。</li>
 *   <li>{@code agent_thought} 二级快速路径：先字符串 {@code indexOf} 判 event 名，再判 {@code "tool":""}
 *       —— 覆盖 99%+ 高频事件不做 JSON 反序列化，实测能顶住单次 1000+ 条的量。</li>
 *   <li>API Key 全程只在 Header 中携带，异常信息只输出 {@link #maskKey} 后的值。</li>
 * </ul>
 */
@Slf4j
public class DifyClient {

    private static final MediaType JSON_MEDIA = MediaType.parse("application/json; charset=utf-8");
    /** 连接超时固定值（秒）；流式请求即使总时长很长，握手本身应该在 10 秒内完成。 */
    private static final long CONNECT_TIMEOUT_SECONDS = 10L;
    /** SSE {@code data: } 行前缀 —— 事件正文所在的行。 */
    private static final String SSE_DATA_PREFIX = "data:";
    /** {@code agent_thought} 事件的 event 字段片段，用于一级快速判定（避免完整 JSON 反序列化）。 */
    private static final String QUICK_EVENT_AGENT_THOUGHT = "\"event\":\"agent_thought\"";
    /**
     * {@code agent_thought} 中 tool 为空字符串的字面量，用于二级快速判定。
     * <p>注意：Dify 的 JSON 输出格式稳定为紧凑无空格形式（{@code "tool":""}）；如果未来 Dify 改为格式化输出
     * （{@code "tool": ""}），这里会退化到完整 JSON 反序列化路径 —— 功能仍正确，只是性能下降一档。
     */
    private static final String QUICK_TOOL_EMPTY = "\"tool\":\"\"";

    /**
     * 全局共享的 OkHttp 基础客户端。
     * <p>每个 {@link OkHttpClient} 内部自带 {@link okhttp3.ConnectionPool} 与 {@link okhttp3.Dispatcher}
     * 线程池，若每次调用都 {@code new} 会累积线程与连接。这里定义单例，各次调用通过
     * {@code BASE_CLIENT.newBuilder().readTimeout(...).build()} 派生 —— 派生实例**共享底层连接池与 Dispatcher**
     * （OkHttp 3.x 明确保证）。参照 {@code Farm2HttpUtils} 的既有姿势。
     */
    private static final OkHttpClient BASE_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build();

    // 工具类：禁用实例化
    private DifyClient() {
    }

    /**
     * Streaming 调用（用于 CHATFLOW / AGENT / COMPLETION）。
     * <p>本方法**阻塞**直到 SSE 流结束（收到 {@code event:message_end} 或流关闭）或异常抛出。
     * 期间通过 {@code handler} 增量回调调用方处理每个事件。
     *
     * @param baseUrl        Dify 服务地址（不含尾部斜杠），例：{@code http://dify.internal/v1}
     * @param apiKey         Dify 应用 API Key
     * @param appType        应用类型（决定请求路径）；WORKFLOW 请走 {@link #invokeWorkflow}
     * @param query          用户提问（{@code CHATFLOW}/{@code AGENT}/{@code COMPLETION} 都要传，Completion 允许为空）
     * @param inputs         传给 Dify 的 {@code inputs} 对象，键值由 Dify 应用端定义
     * @param conversationId 会话 ID（仅 CHATFLOW/AGENT 有意义），空字符串或 null 表示新会话
     * @param user           Dify 的 {@code user} 字段，用于会话隔离与统计
     * @param timeoutSeconds 读取超时（秒），会传给 OkHttp 的 readTimeout
     * @param handler        SSE 事件回调
     */
    public static void invokeStreaming(String baseUrl,
                                       String apiKey,
                                       DifyAppTypeEnum appType,
                                       String query,
                                       Map<String, Object> inputs,
                                       String conversationId,
                                       String user,
                                       int timeoutSeconds,
                                       DifySseEventHandler handler) {
        invokeStreaming(baseUrl, apiKey, appType, query, inputs, conversationId, user,
                timeoutSeconds, handler, CancellationToken.NONE);
    }

    /**
     * Streaming 调用（支持取消）。
     *
     * <p>取消机制：把 OkHttp {@link Call#cancel()} 注册到 {@code token.onCancel}；读 SSE 流的循环
     * 每行检查 {@code token.throwIfCancelled()}，命中即抛 {@link CancelledException} 快速退出，
     * 并由 try-with-resources 关闭到 Dify 的连接，停止 Dify 侧工作流/模型继续生成。
     */
    public static void invokeStreaming(String baseUrl,
                                       String apiKey,
                                       DifyAppTypeEnum appType,
                                       String query,
                                       Map<String, Object> inputs,
                                       String conversationId,
                                       String user,
                                       int timeoutSeconds,
                                       DifySseEventHandler handler,
                                       CancellationToken token) {
        if (appType == DifyAppTypeEnum.WORKFLOW) {
            throw new IllegalArgumentException("WORKFLOW 类型请使用 invokeWorkflow(...)");
        }
        final CancellationToken ct = token != null ? token : CancellationToken.NONE;

        String url = resolveEndpoint(baseUrl, appType);
        Map<String, Object> body = buildStreamingBody(appType, query, inputs, conversationId, user);

        // 派生实例共享 BASE_CLIENT 的连接池与 Dispatcher（OkHttp 3.x 语义保证）
        OkHttpClient client = BASE_CLIENT.newBuilder()
                .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
                .writeTimeout(timeoutSeconds, TimeUnit.SECONDS)
                .build();

        Request request = new Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + apiKey)
                .addHeader("Accept", "text/event-stream")
                .post(RequestBody.create(JSON_MEDIA, FarmJsons.toJson(body)))
                .build();

        Call call = client.newCall(request);
        // 用户点停止时主动关闭到 Dify 的连接
        ct.onCancel(call::cancel);

        try (Response response = call.execute()) {
            if (!response.isSuccessful()) {
                throw translateHttpError(response, apiKey);
            }
            ResponseBody rb = response.body();
            if (rb == null) {
                throw new RuntimeException("Dify 返回空响应体");
            }
            readSseStream(rb.source(), handler, ct);
        } catch (IOException e) {
            // call.cancel() 会让 execute()/readUtf8Line() 抛 IOException("Canceled")：属正常取消
            if (ct.isCancelled()) {
                throw new CancelledException("Dify 生成已被取消");
            }
            // OkHttp IO 异常（连接失败、读取超时、流中途断开）统一封装
            String reason = StringUtils.defaultString(e.getMessage(), e.getClass().getSimpleName());
            if (reason.toLowerCase().contains("timeout")) {
                throw new RuntimeException("Dify 调用超时: " + timeoutSeconds + "s", e);
            }
            throw new RuntimeException("Dify 连接失败: " + reason, e);
        }
    }

    /**
     * Blocking 调用（仅用于 WORKFLOW）。
     * <p>Workflow 没有逐字文本流概念，Dify 会一次性返回完整 JSON。
     *
     * @return 反序列化后的 Workflow 响应；{@code data.status != "succeeded"} 时抛异常
     */
    public static DifyWorkflowResponse invokeWorkflow(String baseUrl,
                                                      String apiKey,
                                                      Map<String, Object> inputs,
                                                      String user,
                                                      int timeoutSeconds) {
        String url = resolveEndpoint(baseUrl, DifyAppTypeEnum.WORKFLOW);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("inputs", inputs == null ? new HashMap<>() : inputs);
        body.put("response_mode", "blocking");
        body.put("user", user);

        // 派生实例共享 BASE_CLIENT 的连接池与 Dispatcher
        OkHttpClient client = BASE_CLIENT.newBuilder()
                .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
                .writeTimeout(timeoutSeconds, TimeUnit.SECONDS)
                .build();

        Request request = new Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + apiKey)
                .post(RequestBody.create(JSON_MEDIA, FarmJsons.toJson(body)))
                .build();

        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw translateHttpError(response, apiKey);
            }
            ResponseBody rb = response.body();
            if (rb == null) {
                throw new RuntimeException("Dify 返回空响应体");
            }
            String json = rb.string();
            DifyWorkflowResponse resp = FarmJsons.toBean(json, DifyWorkflowResponse.class);
            if (resp == null || resp.getData() == null) {
                throw new RuntimeException("Dify Workflow 响应格式异常: " + truncate(json, 200));
            }
            if (!"succeeded".equals(resp.getData().getStatus())) {
                throw new RuntimeException("Dify Workflow 失败(status=" + resp.getData().getStatus()
                        + "): " + StringUtils.defaultString(resp.getData().getError(), "无错误信息"));
            }
            return resp;
        } catch (IOException e) {
            String reason = StringUtils.defaultString(e.getMessage(), e.getClass().getSimpleName());
            if (reason.toLowerCase().contains("timeout")) {
                throw new RuntimeException("Dify 调用超时: " + timeoutSeconds + "s", e);
            }
            throw new RuntimeException("Dify 连接失败: " + reason, e);
        }
    }

    // ============================== 内部实现 ==============================

    /** 拼接 {@code baseUrl} 与端点路径；baseUrl 允许带或不带尾部斜杠。 */
    private static String resolveEndpoint(String baseUrl, DifyAppTypeEnum appType) {
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return switch (appType) {
            case CHATFLOW, AGENT -> base + "/chat-messages";
            case WORKFLOW -> base + "/workflows/run";
            case COMPLETION -> base + "/completion-messages";
        };
    }

    /** 构造 streaming 场景的请求体 —— WORKFLOW 不走这里。 */
    private static Map<String, Object> buildStreamingBody(DifyAppTypeEnum appType,
                                                          String query,
                                                          Map<String, Object> inputs,
                                                          String conversationId,
                                                          String user) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("inputs", inputs == null ? new HashMap<>() : inputs);
        // CHATFLOW / AGENT 必须有 query；COMPLETION 通常用 inputs.query 而 query 字段留空，两种都放没坏处
        body.put("query", StringUtils.defaultString(query));
        body.put("response_mode", "streaming");
        // Dify Chatflow: conversation_id 空串表示新会话；Completion / Workflow 没有该字段（Dify 会忽略）
        body.put("conversation_id", StringUtils.defaultString(conversationId));
        body.put("user", user);
        return body;
    }

    /**
     * SSE 事件流读取主循环。
     * <p>正常情况下 Dify 会在推送 {@code event: message_end} 后主动关连接；本方法通过 dispatch 返回的
     * "should stop" 信号在见到 {@code message_end} 时立即 break —— 避免某些自建 Dify 部署或反向代理配置下
     * ({@code message_end} 已发但连接不立即关) 阻塞到 readTimeout。
     * <p>异常向上抛，由调用方在 {@code try-with-resources} 释放连接。
     */
    private static void readSseStream(BufferedSource source, DifySseEventHandler handler,
                                      CancellationToken ct) throws IOException {
        while (true) {
            // 每行之间检查取消：命中即抛 CancelledException，由上层 try-with-resources 关闭连接
            ct.throwIfCancelled();
            String line = source.readUtf8Line();
            if (line == null) {
                // 流结束（服务端关闭连接）
                return;
            }
            if (line.isEmpty() || !line.startsWith(SSE_DATA_PREFIX)) {
                // 空行是 SSE 事件分隔符；`event: ping` 之类的非 data 行本节点不关心
                continue;
            }
            // 截掉 "data:" 前缀，Dify 通常在冒号后有一个空格但不保证
            String payload = line.substring(SSE_DATA_PREFIX.length()).trim();
            if (payload.isEmpty()) {
                continue;
            }

            // === 二级快速路径：先字符串判定，尽量避免完整 JSON 反序列化 ===
            if (payload.indexOf(QUICK_EVENT_AGENT_THOUGHT) >= 0) {
                // agent_thought 事件
                if (payload.indexOf(QUICK_TOOL_EMPTY) >= 0) {
                    // tool 为空 —— 纯推理链（Key1 场景高频、Key2 场景 100%），只计数
                    handler.onAgentThoughtSkipped();
                    continue;
                }
                // tool 非空 —— 极少数工具调用事件，走完整解析
                dispatchAgentThought(payload, handler);
                continue;
            }

            // === 其他事件走完整 JSON 反序列化 ===
            try {
                JSONObject obj = JSON.parseObject(payload);
                String event = obj.getString("event");
                if (event == null) {
                    continue;
                }
                boolean shouldStop = dispatchNormalEvent(event, obj, handler);
                if (shouldStop) {
                    // 见到 message_end —— 主动 break，避免长连接场景下卡到 readTimeout
                    return;
                }
            } catch (com.alibaba.fastjson2.JSONException e) {
                // 单条事件 JSON 解析失败不应终止整流；只写日志。
                // 注意：这里只能捕获 JSONException，不能用 RuntimeException 兜底——否则 handler
                // （sendToClientMsg）因前端断开抛出的 CloseTalkException 会被误吞，导致读循环继续、
                // 上游到 Dify 的连接不关闭，模型继续生成、token 继续消耗。
                log.warn("Dify SSE 事件解析失败，已跳过。payload={}", truncate(payload, 200));
            }
        }
    }

    /** 分派 tool 非空的 agent_thought 事件 —— 二级快速路径未命中时才走这里。 */
    private static void dispatchAgentThought(String payload, DifySseEventHandler handler) {
        try {
            JSONObject obj = JSON.parseObject(payload);
            String tool = obj.getString("tool");
            String toolInput = obj.getString("tool_input");
            String observation = obj.getString("observation");
            if (StringUtils.isBlank(tool)) {
                // 兜底：如果字符串快速路径漏判（比如 Dify 换了 JSON 格式化风格），这里再兜一次
                handler.onAgentThoughtSkipped();
                return;
            }
            handler.onAgentThought(tool, toolInput, observation);
        } catch (com.alibaba.fastjson2.JSONException e) {
            // 仅吞 JSON 解析错误；handler 抛的 CloseTalkException（前端断开）必须向上冒泡以关闭上游连接、停 token
            log.warn("Dify agent_thought 事件解析失败，已跳过。payload={}", truncate(payload, 200));
        }
    }

    /**
     * 分派非 agent_thought 类型的 SSE 事件。
     *
     * @return {@code true} 表示流已收尾（{@code message_end}），调用方应 break；{@code false} 继续读
     */
    @SuppressWarnings("unchecked")
    private static boolean dispatchNormalEvent(String event, JSONObject obj, DifySseEventHandler handler) {
        switch (event) {
            case "message" -> {
                String answer = obj.getString("answer");
                String cid = obj.getString("conversation_id");
                handler.onMessage(StringUtils.defaultString(answer), cid);
            }
            case "agent_message" -> {
                String answer = obj.getString("answer");
                String cid = obj.getString("conversation_id");
                handler.onAgentMessage(StringUtils.defaultString(answer), cid);
            }
            case "message_end" -> {
                String cid = obj.getString("conversation_id");
                Object meta = obj.get("metadata");
                Map<String, Object> metadata = meta instanceof Map ? (Map<String, Object>) meta : null;
                handler.onMessageEnd(cid, metadata);
                return true;   // ★ 收尾信号，主循环 break
            }
            case "error" -> {
                String code = obj.getString("code");
                String message = obj.getString("message");
                throw new RuntimeException("Dify SSE 错误 (code=" + code + "): "
                        + StringUtils.defaultString(message, "无错误信息"));
            }
            case "ping" -> {
                // 心跳，忽略
            }
            default -> {
                // message_file / workflow_started / node_finished 等：本期不处理
                if (log.isDebugEnabled()) {
                    log.debug("Dify SSE 忽略事件: {}", event);
                }
            }
        }
        return false;
    }

    /**
     * 把 4xx/5xx 响应转成带用户可读消息的 RuntimeException。
     * <p>特别识别"应用类型不匹配"类错误（400 + {@code not_workflow_app}/{@code not_chat_app}/
     * "Agent App only supports streaming" 等），给出更明确的提示。
     */
    private static RuntimeException translateHttpError(Response response, String apiKey) {
        int status = response.code();
        String body = "";
        try {
            ResponseBody rb = response.body();
            if (rb != null) {
                body = rb.string();
            }
        } catch (IOException ignored) {
            // 读 body 失败不影响主流程；用状态码兜底
        }

        // 尝试从 body 里抠 code / message
        String code = null;
        String message = null;
        try {
            if (!body.isEmpty()) {
                JSONObject obj = JSON.parseObject(body);
                code = obj.getString("code");
                message = obj.getString("message");
            }
        } catch (RuntimeException ignored) {
            // 非 JSON body，用截断的原文即可
        }

        if (status == 401) {
            return new RuntimeException("Dify 认证失败，请检查 api_key（" + maskKey(apiKey) + "）");
        }

        // 应用类型不匹配：Dify 会返回 400，body 里 code 为 not_workflow_app / not_chat_app 等，
        // 或 Agent 应用被以 blocking 模式调用时 message="Agent App only supports streaming response mode"
        if (status == 400
                && (StringUtils.startsWith(code, "not_") || StringUtils.startsWith(code, "invalid_")
                    || (message != null && message.toLowerCase().contains("only supports")))) {
            return new RuntimeException("Dify 应用类型不匹配（请检查 app_type 与 Key 对应的 Dify 应用类型是否一致）: "
                    + StringUtils.defaultString(code, "-") + " " + StringUtils.defaultString(message, ""));
        }

        String msg = StringUtils.defaultString(message,
                body.isEmpty() ? "HTTP " + status : truncate(body, 200));
        return new RuntimeException("Dify 调用失败 (HTTP " + status
                + (code != null ? ", code=" + code : "") + "): " + msg);
    }

    /**
     * API Key 脱敏：{@code app-xxxx****xxxx} 形式，保留前后各 4 字符。
     * <p>用于日志与错误信息，避免 Key 泄露到运维日志。
     */
    public static String maskKey(String apiKey) {
        if (StringUtils.isBlank(apiKey)) {
            return "";
        }
        if (apiKey.length() <= 12) {
            return "****";
        }
        return apiKey.substring(0, 8) + "****" + apiKey.substring(apiKey.length() - 4);
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() > max ? s.substring(0, max) + "..." : s;
    }
}
