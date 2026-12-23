package org.farm2.aiflow.app.component.impl;

import com.alibaba.fastjson2.JSON;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.component.enums.AiAppMsgTypeEnum;
import org.farm2.aiflow.app.component.enums.AiAppValsEnum;
import org.farm2.aiflow.app.component.inter.FarmAppComponentInter;
import org.farm2.aiflow.app.component.utils.AppComponentUtils;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.paras.enums.JsonParamFieldType;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.app.paras.model.JsonParamOption;
import org.farm2.aiflow.dify.client.DifyClient;
import org.farm2.aiflow.dify.client.DifySseEventHandler;
import org.farm2.aiflow.dify.dto.DifyWorkflowResponse;
import org.farm2.aiflow.dify.enums.DifyAppTypeEnum;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 调用 Dify 应用节点（{@code APPCOM-DIFY-INVOKE}）。
 * <p>
 * 详见 docs/requirement/conception/aiflow-dify-node-design.md（v1.3）。核心要点：
 * <ul>
 *   <li><b>双重语义</b>：对 Dify 端 CHATFLOW/AGENT/COMPLETION 走 streaming，对流程引擎始终呈现 blocking；
 *       WORKFLOW 内外都是 blocking。</li>
 *   <li><b>用户可见性</b>：streaming 场景把 Dify 每个 answer 增量通过 {@link AiAppRunnerContext#sendToClientMsg}
 *       (USER_MSG) 实时转发到前端 SSE 通道 —— 前端渲染逻辑与 {@code APPCOM-LLMTALK-USERMSG} 完全一致，无需前端改动。</li>
 *   <li><b>Agent 兼容性</b>：兼容"新旧 Agent"两种事件流变体（详见 §12.4）：
 *       <ul>
 *         <li>看到 {@code agent_message} 就置 {@code seenAgentMessage=true} 并转发</li>
 *         <li>末尾 {@code message} 事件在 {@code seenAgentMessage=true} 时被忽略（防止答案在用户端复读）</li>
 *       </ul></li>
 *   <li><b>思考状态展示</b>：{@code agent_thought.tool} 非空时通过 SYS_MSG 推送工具调用信息，
 *       按 {@code (tool, tool_input)} 去重，避免 Dify 同一次工具调用反复推送几十上百次。</li>
 *   <li><b>失败处理</b>：沿用全组件统一约定 —— 节点内 try/catch 做 {@code log(ERROR)} +
 *       {@code sendToClientMsg(SYS_MSG)} 后上抛，由引擎统一标记节点失败、结束流程并关闭连接
 *       （组件不直接调用 {@code context.close()}）；客户端主动断开（CloseTalkException）为正常路径，静默返回。</li>
 * </ul>
 */
@Slf4j
public class FarmAppComponentDifyImpl implements FarmAppComponentInter {

    /** 用户提示词字段中最大变量注入长度、observation 截断阈值，避免 SYS_MSG 里塞进 KB 级文本 */
    private static final int MAX_TOOL_OUTPUT_CHARS = 500;

    @Override
    public String getTitle() {
        return "调用 Dify 应用";
    }

    @Override
    public String getModelKey() {
        return "APPCOM-DIFY-INVOKE";
    }

    @Override
    public String getDescription() {
        return "调用外部 Dify 平台中已发布的 Chatflow / Agent / Workflow / Completion 应用；"
                + "Chatflow/Agent/Completion 结果通过 SSE 实时推送给用户";
    }

    @Override
    public void run(Map<String, Object> params, AiAppRunnerContext context) {
        context.log(getTitle(), "---组件开始---", AiAppLogEnums.Debug);
        try {
            // ============ 1. 读取 & 校验参数 ============
            String baseUrl = requireNonBlank(params, "base_url");
            String apiKey = requireNonBlank(params, "api_key");
            String appTypeRaw = requireNonBlank(params, "app_type");
            DifyAppTypeEnum appType;
            try {
                appType = DifyAppTypeEnum.valueOf(appTypeRaw);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("参数 'app_type' 无效: " + appTypeRaw);
            }
            String outputVar = requireNonBlank(params, "output_var_name");
            int timeout = clamp(toInt(params.get("timeout_seconds"), 60), 5, 600);
            boolean showThinking = toBool(params.get("show_thinking"), true);

            // ============ 2. 模板替换 ============
            // query 走标准 {{{VAR}}} 模板替换（与 LLM 节点一致）
            String query = AppComponentUtils.insertParas(
                    StringUtils.defaultString((String) params.get("query")), context);
            // inputs_json 是用户手写 JSON 字符串；先替换模板再解析成 Map
            Map<String, Object> inputs = parseAndReplaceInputsJson(
                    (String) params.get("inputs_json"), context);

            // ============ 3. 会话 ID 与 user 标识 ============
            String convVar = trimToNull((String) params.get("conversation_var_name"));
            String conversationId = null;
            if (convVar != null && !"NONE".equals(convVar)) {
                conversationId = context.getParaString(convVar);
            }
            String userVar = trimToNull((String) params.get("user_var_name"));
            String user;
            if (userVar != null && !"NONE".equals(userVar)) {
                String v = context.getParaString(userVar);
                user = StringUtils.isBlank(v) ? defaultUser(context) : v;
            } else {
                user = defaultUser(context);
            }

            // ============ 4. 记调用日志（Key 脱敏） ============
            context.log("Dify 调用",
                    "app_type=" + appType + ", base_url=" + baseUrl
                            + ", api_key=" + DifyClient.maskKey(apiKey)
                            + ", user=" + user
                            + (conversationId != null ? ", conversation_id=" + conversationId : ""),
                    AiAppLogEnums.Info);
            long t0 = System.currentTimeMillis();

            // ============ 5. 分派调用 ============
            // 用 isStreaming() 表意：streaming/blocking 分派是应用类型的固有属性
            if (appType.isStreaming()) {
                runStreaming(baseUrl, apiKey, appType, query, inputs, conversationId, user, timeout,
                        outputVar, convVar, showThinking, context);
            } else {
                runWorkflow(baseUrl, apiKey, inputs, user, timeout, outputVar,
                        (String) params.get("output_field_path"), context);
            }

            long elapsed = System.currentTimeMillis() - t0;
            context.log("Dify 响应", "耗时=" + elapsed + "ms", AiAppLogEnums.Info);
            context.log(getTitle(), "---组件结束---", AiAppLogEnums.Debug);
        } catch (Exception e) {
            if (AppComponentUtils.isClientAbort(e)) {
                // 前端中途断开 SSE（关闭/跳转/停止生成）导致连接关闭，属正常现象：
                // 不打 ERROR 堆栈，也不向已断开的连接发送“节点执行失败”，仅 debug 一行。
                // 此时上游到 Dify 的流式连接已随异常冒泡被 try-with-resources 关闭，token 停止消耗。
                log.debug("客户端中止 Dify 流（正常）：{}", e.getMessage());
                return;
            }
            log.error("Dify 节点执行失败", e);
            String errMsg = StringUtils.defaultString(e.getMessage(), "未知错误");
            // 记录与告知前端时逐步隔离（emitter 异常时 log/send 自身可能抛 CloseTalkException），
            // 最后统一上抛，由引擎标记节点失败并结束流程（组件不再直接关闭连接）
            try {
                context.log(getModelKey(), errMsg, AiAppLogEnums.Error);
            } catch (Exception ignore) {
                // emitter 已断开等场景，忽略
            }
            try {
                context.sendToClientMsg("Dify 节点执行失败: " + errMsg, AiAppMsgTypeEnum.SYS_MSG);
            } catch (Exception ignore) {
                // 同上
            }
            throw new RuntimeException("Dify 节点执行失败: " + errMsg, e);
        }
    }

    // ============================== Workflow 分支 ==============================

    private void runWorkflow(String baseUrl, String apiKey, Map<String, Object> inputs,
                             String user, int timeout, String outputVar,
                             String outputFieldPath, AiAppRunnerContext context) {
        DifyWorkflowResponse resp = DifyClient.invokeWorkflow(baseUrl, apiKey, inputs, user, timeout);
        Object output = extractWorkflowOutput(resp, outputFieldPath);
        context.setParas(outputVar, output);
        if (resp.getData() != null && resp.getData().getTotal_tokens() != null) {
            context.log("Dify Workflow",
                    "status=" + resp.getData().getStatus()
                            + ", total_tokens=" + resp.getData().getTotal_tokens()
                            + ", elapsed_time=" + resp.getData().getElapsed_time(),
                    AiAppLogEnums.Info);
        }
    }

    /**
     * 从 Workflow 响应里按 {@code output_field_path} 抽取输出。
     * <p>默认 {@code data.outputs}（整个对象）；用户填写路径时按点分递归取。
     */
    private Object extractWorkflowOutput(DifyWorkflowResponse resp, String path) {
        Map<String, Object> outputs = resp.getData() == null ? null : resp.getData().getOutputs();
        if (StringUtils.isBlank(path) || "data.outputs".equals(path)) {
            return outputs; // 返回整个 outputs 对象
        }
        // 支持 data.outputs.xxx 或 outputs.xxx 或直接 xxx（前两种前缀都从 outputs 开始截）
        String key = path;
        if (key.startsWith("data.outputs.")) {
            key = key.substring("data.outputs.".length());
        } else if (key.startsWith("outputs.")) {
            key = key.substring("outputs.".length());
        }
        Object cur = outputs;
        for (String seg : key.split("\\.")) {
            if (!(cur instanceof Map<?, ?> m)) {
                return null;
            }
            cur = m.get(seg);
        }
        return cur;
    }

    // ============================== Streaming 分支 ==============================

    private void runStreaming(String baseUrl, String apiKey, DifyAppTypeEnum appType,
                              String query, Map<String, Object> inputs, String conversationId,
                              String user, int timeout, String outputVar, String convVar,
                              boolean showThinking, AiAppRunnerContext context) {
        StringBuilder answerBuf = new StringBuilder();
        // 用长度为 1 的数组承载可变引用，避免 lambda 内部对局部变量的重赋值限制
        String[] convIdHolder = new String[]{conversationId};

        DifyClient.invokeStreaming(baseUrl, apiKey, appType, query, inputs, conversationId, user, timeout,
                new DifySseEventHandler() {
                    /** 是否已经至少收到过一条 agent_message —— Agent 场景末尾 message 快照判据 */
                    private boolean seenAgentMessage = false;
                    /** agent_thought 被跳过的次数（tool 为空的高频事件），用于流末尾的 Debug 汇总 */
                    private int thoughtSkipped = 0;
                    /**
                     * 已宣告过的工具调用集合，按 tool + "|" + toolInput 去重。
                     * <p>Dify 同一次工具调用会随 thought 累积推送几十上百次相同的 (tool, toolInput)，
                     * 不去重会让用户端刷屏。
                     */
                    private final Set<String> announcedTools = new HashSet<>();

                    @Override
                    public void onAgentMessage(String delta, String cid) {
                        seenAgentMessage = true;
                        if (cid != null) {
                            convIdHolder[0] = cid;
                        }
                        if (StringUtils.isEmpty(delta)) {
                            return;
                        }
                        answerBuf.append(delta);
                        // ★ Agent 场景正文流：实时推送给用户
                        context.sendToClientMsg(delta, AiAppMsgTypeEnum.USER_MSG);
                    }

                    @Override
                    public void onMessage(String delta, String cid) {
                        if (cid != null) {
                            convIdHolder[0] = cid;
                        }
                        if (seenAgentMessage) {
                            // Agent 场景末尾的 message 是完整答案快照，不能再推送（会复读一遍）
                            return;
                        }
                        if (StringUtils.isEmpty(delta)) {
                            return;
                        }
                        answerBuf.append(delta);
                        // ★ Chatflow / Completion 场景正文流
                        context.sendToClientMsg(delta, AiAppMsgTypeEnum.USER_MSG);
                    }

                    @Override
                    public void onAgentThoughtSkipped() {
                        thoughtSkipped++;
                    }

                    @Override
                    public void onAgentThought(String tool, String toolInput, String observation) {
                        if (!showThinking) {
                            return;
                        }
                        // dedup：同一 (tool, toolInput) 只宣告一次
                        String key = tool + "|" + StringUtils.defaultString(toolInput);
                        if (!announcedTools.add(key)) {
                            return;
                        }
                        StringBuilder sb = new StringBuilder("调用工具：").append(tool);
                        if (StringUtils.isNotBlank(toolInput)) {
                            sb.append("\n入参：").append(truncate(toolInput, MAX_TOOL_OUTPUT_CHARS));
                        }
                        if (StringUtils.isNotBlank(observation)) {
                            sb.append("\n结果：").append(truncate(observation, MAX_TOOL_OUTPUT_CHARS));
                        }
                        // 用 SYS_MSG 走 .skc_line_think 灰体样式；前端不用改
                        context.sendToClientMsg(sb.toString(), AiAppMsgTypeEnum.SYS_MSG);
                        context.sendToClientMsg(AiAppMsgTypeEnum.SYS_BR);
                    }

                    @Override
                    public void onMessageEnd(String cid, Map<String, Object> metadata) {
                        if (cid != null) {
                            convIdHolder[0] = cid;
                        }
                        if (thoughtSkipped > 0) {
                            context.log("Dify agent_thought 忽略数",
                                    String.valueOf(thoughtSkipped), AiAppLogEnums.Debug);
                        }
                        if (metadata != null && metadata.get("usage") instanceof Map<?, ?> usage) {
                            context.log("Dify usage",
                                    "total_tokens=" + usage.get("total_tokens")
                                            + ", latency=" + usage.get("latency"),
                                    AiAppLogEnums.Info);
                        }
                    }
                }, context.getCancellationToken());

        // 流结束后回写上下文
        context.setParas(outputVar, answerBuf.toString());
        if (convVar != null && !"NONE".equals(convVar) && convIdHolder[0] != null) {
            context.setParas(convVar, convIdHolder[0]);
        }
    }

    // ============================== 参数处理工具 ==============================

    /**
     * 解析 {@code inputs_json} 字段：先解析成 Map，再对每个 String 类型的 value 做 {@code {{{VAR}}}} 模板替换。
     * <p>空字符串 / {@code "{}"} / null 都返回空 Map，不抛异常。
     * <p><b>顺序说明</b>：必须"先解析后替换"，不能"先替换后解析"—— 如果反过来，用户输入里的双引号、
     * 换行等特殊字符会破坏 JSON 结构（例如变量值 {@code 他说"你好"} 会让整个 JSON 失效）。
     * 详见设计文档 §10 反例。
     */
    private Map<String, Object> parseAndReplaceInputsJson(String raw, AiAppRunnerContext context) {
        if (StringUtils.isBlank(raw) || "{}".equals(raw.trim())) {
            return new HashMap<>();
        }
        Map<String, Object> map;
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> parsed = JSON.parseObject(raw, Map.class);
            map = parsed == null ? new HashMap<>() : parsed;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("参数 'inputs_json' 不是合法 JSON: " + e.getMessage());
        }
        // 逐个 value 做模板替换 —— 只对 String 类型；数字/布尔/嵌套对象保持原样
        // 若嵌套对象里也有模板需求，本期不支持（Dify inputs 一般是扁平 key-value）
        map.replaceAll((k, v) -> {
            if (v instanceof String s) {
                return AppComponentUtils.insertParas(s, context);
            }
            return v;
        });
        return map;
    }

    private static String requireNonBlank(Map<String, Object> params, String key) {
        Object v = params.get(key);
        String s = v == null ? null : v.toString();
        if (StringUtils.isBlank(s)) {
            throw new IllegalArgumentException("参数 '" + key + "' 不能为空");
        }
        return s;
    }

    private static String trimToNull(String s) {
        return StringUtils.isBlank(s) ? null : s.trim();
    }

    private static int toInt(Object v, int def) {
        if (v == null) return def;
        if (v instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(v.toString().trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static boolean toBool(Object v, boolean def) {
        if (v == null) return def;
        if (v instanceof Boolean b) return b;
        String s = v.toString().trim().toLowerCase();
        if ("true".equals(s) || "1".equals(s)) return true;
        if ("false".equals(s) || "0".equals(s)) return false;
        return def;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) + "..." : s;
    }

    /**
     * 计算传给 Dify 的 {@code user} 字段。
     * <p><b>关键约束</b>：Dify 侧 {@code conversation_id} 归属某个 {@code user}，跨 user 使用会被拒绝。
     * 因此本节点必须保证"同一逻辑对话的多轮之间 user 稳定"。而 {@code context.getId()} 是每轮新生成的
     * UUID32，不能用它 —— 只能取"跨轮稳定"的标识：优先当前登录用户名，兜底流程应用 key（同一流程实例的所有轮次一致）。
     * <p>详见设计文档 §9 假设与 §7.3 关键取舍。
     */
    private static String defaultUser(AiAppRunnerContext context) {
        if (context.getCurrentUser() != null
                && StringUtils.isNotBlank(context.getCurrentUser().getLoginname())) {
            return "skc-" + context.getCurrentUser().getLoginname();
        }
        // 兜底：aiFlowAppKey 在同一流程实例的所有轮次里保持一致
        String appKey = context.getAiFlowAppKey();
        return "skc-app-" + StringUtils.defaultIfBlank(appKey, "anonymous");
    }

    // ============================== 参数表单定义 ==============================

    @Override
    public List<JsonParamFieldModel> getParams() {
        // 参照 FarmAppComponentBackUserLlmTalkImpl / FarmAppComponentSendMsgImpl 的写法。
        // 注意：SELECT 类型的默认值必须与 options 中某个 value 匹配，否则前端下拉框显示空。
        Map<String, Object> emptyInputs = new LinkedHashMap<>();
        return List.of(
                JsonParamFieldModel.getInstance("base_url", "Dify 服务地址",
                        JsonParamFieldType.TEXT, "",
                        "自建 Dify 的 API 基础地址，例：http://dify.internal/v1（不含尾部斜杠）"),
                JsonParamFieldModel.getInstance("api_key", "API Key",
                        JsonParamFieldType.PASSWORD, "",
                        "Dify 应用的 API Key（形如 app-xxxxxxxx）"),
                JsonParamFieldModel.getInstance("app_type", "应用类型",
                        JsonParamFieldType.SELECT, DifyAppTypeEnum.CHATFLOW.name(),
                        List.of(
                                new JsonParamOption("Chatflow / Chat", DifyAppTypeEnum.CHATFLOW.name()),
                                new JsonParamOption("Agent（工具调用型）", DifyAppTypeEnum.AGENT.name()),
                                new JsonParamOption("Workflow", DifyAppTypeEnum.WORKFLOW.name()),
                                new JsonParamOption("Completion", DifyAppTypeEnum.COMPLETION.name())
                        )),
                JsonParamFieldModel.getInstance("query", "用户提问",
                        JsonParamFieldType.TEXTAREA, "{{{MSG_FROM_USER}}}",
                        AiAppValsEnum.getHelpText()),
                JsonParamFieldModel.getInstance("inputs_json", "输入参数 JSON",
                        JsonParamFieldType.TEXTAREA, JSON.toJSONString(emptyInputs),
                        AiAppValsEnum.getHelpText()).addRequired(false),
                JsonParamFieldModel.getInstance("output_var_name", "输出写入变量",
                        JsonParamFieldType.SELECT, AiAppValsEnum.MSG_BACK_MSG.getKey(),
                        AppComponentUtils.getAppContextVals()),
                JsonParamFieldModel.getInstance("conversation_var_name", "会话 ID 变量",
                        JsonParamFieldType.SELECT, "NONE",
                        AppComponentUtils.getAppContextVals()).addRequired(false),
                JsonParamFieldModel.getInstance("user_var_name", "用户标识变量",
                        JsonParamFieldType.SELECT, "NONE",
                        AppComponentUtils.getAppContextVals()).addRequired(false),
                JsonParamFieldModel.getInstance("timeout_seconds", "超时(秒)",
                        JsonParamFieldType.NUMBER, 60).addRequired(false),
                JsonParamFieldModel.getInstance("show_thinking", "展示 Agent 思考状态",
                        JsonParamFieldType.SWITCH, true,
                        "仅 AGENT 有意义：开启后把工具调用信息（工具名/入参/结果）通过灰体思考消息推给用户")
                        .addRequired(false),
                JsonParamFieldModel.getInstance("output_field_path", "输出字段路径",
                        JsonParamFieldType.TEXT, "",
                        "WORKFLOW 场景可选，例 data.outputs.result；空则取整个 data.outputs。"
                                + "streaming 场景该字段被忽略").addRequired(false)
        );
    }

}
