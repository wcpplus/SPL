package org.farm2.aiflow.app.model;

import com.farm2.llm.client.CancellationToken;
import com.farm2.llm.client.exceptions.ClientAbortUtils;
import com.farm2.llm.client.exceptions.CloseTalkException;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.component.enums.AiAppMsgTypeEnum;
import org.farm2.aiflow.app.component.enums.AiAppValsEnum;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.event.face.FarmRamLogs;
import org.farm2.base.utils.FarmAccessLimitUtils;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.llm.utils.LlmEmetMsgUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.json.FarmJsons;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 智能应用上下文
 */
@Getter
@Slf4j
public class AiAppRunnerContext {
    private final String id;//应用ID，通过id可以从缓存中取出应用上下文
    private SseEmitter emitter;//前端会话
    @Getter
    private List<AiMsgDto> hisMsgs;//历史消息
    private final List<String> toClientMsgBacks = new ArrayList<>();//备份返回客户端的消息
    private final String aiFlowAppKey;//智能应用key
    @Setter
    private FarmUserContext currentUser;
    private String logLevel = AiAppLogEnums.None.name();
    /**
     * 上下文变量表。运行主线程写入为主，但 SSE 生命周期回调线程（onCompletion/onError）与
     * 模型客户端的流式回调线程也可能触达，使用并发容器兜底（消除"目前恰好单线程"的隐性依赖）
     */
    private final Map<AiAppValsEnum, Object> paras = new ConcurrentHashMap<>();
    /**
     * 节点执行轨迹（仅调试模式采集，随上下文在内存中保留）
     */
    private final List<AiAppNodeRun> nodeRuns = new ArrayList<>();
    /**
     * 正在执行的节点（引擎在节点run前设置，log自动归入该节点）
     */
    private AiAppNodeRun currentNodeRun;

    /**
     * 本次运行的取消信号。随上下文创建，贯穿整个 run；前端断开/超时/点停止都会触发它，
     * 模型客户端据此关闭到模型的 HTTP 连接、停止生成（节省 token）。
     */
    @Getter
    private final CancellationToken cancellationToken = new CancellationToken();

    /**
     * 正在运行（SSE 已建立、run 未结束）的上下文注册表。
     *
     * <p>必须独立于 {@link FarmCacheKeys#AI_APP_CONTEXT}：{@link #getContent(String)} 在 /stream
     * 建立时就把上下文从 AI_APP_CONTEXT 移除并转入 HIS_CONTEXT，因此 /stop 无法再从那里找到它。
     * 这里单独登记“活着的 run”，供 stop 接口按 id 取到 token。run 结束（{@link #close()}）即移除。
     */
    private static final Map<String, AiAppRunnerContext> ACTIVE_RUNS = new ConcurrentHashMap<>();

    public AiAppRunnerContext() {
        this.id = "NONE";
        this.aiFlowAppKey = "NONE";
    }

    public AiAppRunnerContext(String aiFlowAppKey) {
        this.id = FarmUUID.getUUID32();
        this.aiFlowAppKey = aiFlowAppKey;
        FarmCaches.getInstance().putCacheData(this.id, this, FarmCacheKeys.AI_APP_CONTEXT);
    }

    public void setLogLevel(String logLevel) {
        //入参来自前端，非法值不应导致 500：降级为 None（关闭轨迹），并忽略大小写
        if (logLevel != null) {
            for (AiAppLogEnums level : AiAppLogEnums.values()) {
                if (level.name().equalsIgnoreCase(logLevel.trim())) {
                    this.logLevel = level.name();
                    return;
                }
            }
        }
        this.logLevel = AiAppLogEnums.None.name();
    }

    public static AiAppRunnerContext getContent(String id) {
        // 先从缓存获取 context
        AiAppRunnerContext context = FarmCaches.getInstance().getCacheData(id, FarmCacheKeys.AI_APP_CONTEXT);
        if (context == null) {
            throw new RuntimeException("会话已过期或不存在，请重新发起请求");
        }
        // 访问限流检查（基于用户和IP）
        String userKey = context.getCurrentUser() != null ? context.getCurrentUser().getLoginname() : null;
        FarmAccessLimitUtils.checkLimit("ai_run", userKey);
        // 从缓存中移除（一次性消费，防止重复使用）
        FarmCaches.getInstance().removeCacheData(id, FarmCacheKeys.AI_APP_CONTEXT);
        // 将当前 context 存入历史缓存，供后续多轮对话读取（TTI 2小时）
        FarmCaches.getInstance().putCacheData(id, context, FarmCacheKeys.AI_APP_HIS_CONTEXT);
        return context;
    }

    /**
     * 记录一个运行日志
     */
    public void log(String msg, AiAppLogEnums aiAppLogEnums) {
        log(null, msg, aiAppLogEnums);
    }

    public void log(String tip, String msg, AiAppLogEnums aiAppLogEnums) {
        String logMsg = (StringUtils.isNotBlank(tip) ? ("\n<b>" + tip + "</b>:") : "") + msg + "\n";
        logMsg = "<span class='skc_line_" + aiAppLogEnums.name().toLowerCase() + "'>" + Farm2HtmlUtils.getTextByHtml(logMsg) + "</span>";
        FarmRamLogs.log(id, logMsg);
        //调试模式下日志同时归入当前节点轨迹（同字符串引用，无双倍内存占用）
        if (currentNodeRun != null) {
            currentNodeRun.getLogs().add(logMsg);
        }
        if (logLevel.equals(AiAppLogEnums.None.name())) {
            return;
        }
        if (aiAppLogEnums.equals(AiAppLogEnums.Error)) {
            log.error(logMsg);
            if (emitter != null) {
                sendToEmitter(logMsg);
            }
        }
        if (logLevel.equals(AiAppLogEnums.Error.name())) {
            return;
        }
        if (aiAppLogEnums.equals(AiAppLogEnums.Warn)) {
            log.warn(logMsg);
            if (emitter != null) {
                sendToEmitter(logMsg);
            }
        }
        if (logLevel.equals(AiAppLogEnums.Warn.name())) {
            return;
        }
        if (aiAppLogEnums.equals(AiAppLogEnums.Info)) {
            log.info(logMsg);
            if (emitter != null) {
                sendToEmitter(logMsg);
            }
        }
        if (logLevel.equals(AiAppLogEnums.Info.name())) {
            return;
        }
        if (aiAppLogEnums.equals(AiAppLogEnums.Debug)) {
            log.debug(logMsg);
            if (emitter != null) {
                sendToEmitter(logMsg);
            }
        }
    }


    /**
     * 是否开启执行轨迹采集（调试模式：logLevel非None）
     * 正式聊天/开放API不传logLevel（None），轨迹完全关闭，不产生任何额外开销
     */
    public boolean isTraceEnabled() {
        return !logLevel.equals(AiAppLogEnums.None.name());
    }

    /**
     * 节点开始执行（引擎在节点run前调用，之后的log自动归入该节点）
     */
    public void nodeStart(String nodeId, String title, String nodeType, int seq, Map<String, Object> params) {
        AiAppNodeRun nodeRun = new AiAppNodeRun();
        nodeRun.setSeq(seq);
        nodeRun.setNodeId(nodeId);
        nodeRun.setTitle(title);
        nodeRun.setNodeType(nodeType);
        nodeRun.setStartMs(System.currentTimeMillis());
        nodeRun.setInputParams(params);
        nodeRuns.add(nodeRun);
        this.currentNodeRun = nodeRun;
    }

    /**
     * 节点执行成功
     */
    public void nodeEndSuccess(long costMs) {
        if (currentNodeRun != null) {
            currentNodeRun.setCostMs(costMs);
            currentNodeRun.setStatus(AiAppNodeRun.Status.SUCCESS);
            currentNodeRun = null;
        }
    }

    /**
     * 节点执行异常
     */
    public void nodeEndError(long costMs, String errMsg) {
        if (currentNodeRun != null) {
            currentNodeRun.setCostMs(costMs);
            currentNodeRun.setStatus(AiAppNodeRun.Status.ERROR);
            currentNodeRun.setSummary("异常:" + errMsg);
            currentNodeRun = null;
        }
    }

    /**
     * 组件上报一句话摘要（如"召回5条切片"）。无当前节点时静默忽略
     */
    public void setNodeSummary(String summary) {
        if (currentNodeRun != null) {
            currentNodeRun.setSummary(summary);
        }
    }

    /**
     * LLM类组件上报模型的实际输入/输出（供流程测试节点详情展示）。
     * 无当前节点时静默忽略；仅通过runTrace接口查询，不随SSE事件帧推送（避免KB级数据占帧）。
     */
    public void setNodeModelIO(String modelInput, String modelOutput) {
        if (currentNodeRun != null) {
            currentNodeRun.setModelInput(modelInput);
            currentNodeRun.setModelOutput(modelOutput);
        }
    }

    /**
     * 检索类组件上报召回切片明细（供流程测试节点详情展示）。
     * 与setNodeModelIO同理：无当前节点时静默忽略；仅通过runTrace接口查询，不随SSE事件帧推送。
     */
    public void setNodeRecallDocs(List<Map<String, Object>> recallDocs) {
        if (currentNodeRun != null) {
            currentNodeRun.setRecallDocs(recallDocs);
        }
    }

    /**
     * 发送流程追踪事件（SSE命名事件，JSON载荷，如node_start/node_end/flow_end）。
     * 仅在调试模式且SSE已建立时发送；旧客户端只监听message事件，对命名事件零感知。
     */
    public void sendTraceEvent(String eventName, Object data) {
        if (!isTraceEnabled() || emitter == null) {
            return;
        }
        doSend(SseEmitter.event().name(eventName).data(FarmJsons.toJson(data)));
    }

    public void initSseEmitter(long timeoutSecond) {
        this.emitter = new SseEmitter(timeoutSecond * 1000);
        // SSE 被动结束（客户端关闭/跳转、网络中断、容器超时）时，联动取消模型生成：
        // 这些场景下没有显式 /stop 调用，只能靠 emitter 生命周期回调捕获。
        // 回调触发后 cancellationToken.cancel() 会关闭各模型客户端注册的 HTTP 连接。
        this.emitter.onCompletion(() -> {
            ACTIVE_RUNS.remove(id);
            cancellationToken.cancel();
        });
        this.emitter.onTimeout(() -> {
            log.debug("AI 流超时，取消模型生成：{}", id);
            ACTIVE_RUNS.remove(id);
            cancellationToken.cancel();
        });
        this.emitter.onError(t -> {
            if (isClientAbort(t)) {
                log.debug("AI 流连接中断（正常）：{}", t.toString());
            } else {
                log.warn("AI 流发生错误：{}", t == null ? null : t.getMessage());
            }
            ACTIVE_RUNS.remove(id);
            cancellationToken.cancel();
        });
        // 登记为“正在运行”，供 /stop 按 id 找到并取消（getContent 已把它移出 AI_APP_CONTEXT）
        ACTIVE_RUNS.put(id, this);
    }

    /**
     * 按 id 查找正在运行的上下文（供 stop 接口使用）。找不到返回 null（已结束/过期）。
     */
    public static AiAppRunnerContext getActiveRun(String id) {
        if (id == null) {
            return null;
        }
        return ACTIVE_RUNS.get(id);
    }

    /**
     * 用户主动停止：触发取消信号（模型客户端据此关闭连接、停止生成）。幂等。
     */
    public void cancel() {
        cancellationToken.cancel();
    }

    public void setHistoryMsgs(List<String> historyIds) {
        List<AiMsgDto> hisMsgs = new ArrayList<>();
        if (historyIds != null) {
            for (String id : historyIds) {
                // 优先从历史缓存读取（会话结束后长期保留），降级到当前上下文缓存
                AiAppRunnerContext msg = FarmCaches.getInstance().getCacheData(id, FarmCacheKeys.AI_APP_HIS_CONTEXT);
                if (msg == null) {
                    continue;
                }
                String userMsg = msg.getParaString(AiAppValsEnum.MSG_FROM_USER.getKey());
                String backMsg = msg.getParaString(AiAppValsEnum.MSG_BACK_MSG.getKey());
                if (StringUtils.isBlank(userMsg) || StringUtils.isBlank(backMsg)) {
                    continue;
                }
                hisMsgs.add(new AiMsgDto(id, userMsg, backMsg));
            }
        }
        this.hisMsgs = hisMsgs;
        this.setParas(AiAppValsEnum.HISTORY_MSG_LIST.getKey(), hisMsgs.stream().map(SkcAiHistoryMsg::new).toList());
        this.setParas(AiAppValsEnum.HISTORY_MSG_SIZE.getKey(), hisMsgs.size());
    }

    public void sendToClientMsg(String msg, AiAppMsgTypeEnum type) {
        if (type.equals(AiAppMsgTypeEnum.SYS_MSG)) {
            //多行内容必须把换行转为 <br/> 再包 span：前端经 marked 处理时空行会把段落切出 span 之外，
            //导致只有首段是灰色思考样式、后续段落显示为正文样式（实踩：Agent 工具结果含空行）
            String safeMsg = msg == null ? "" : msg.replace("\r\n", "\n").replace("\n", "<br/>");
            sendToEmitter("<span class='skc_line_think'>" + safeMsg + "</span>");
        } else {
            sendToEmitter(msg);
        }
    }

    public void sendToClientSysMsg_Start() {
        sendToEmitter("<span class='skc_line_think'>");
    }

    public void sendToClientSysMsg_End() {
        sendToEmitter("</span>");
    }

    public void sendToClientMsg(AiAppMsgTypeEnum type) {
        if (type.equals(AiAppMsgTypeEnum.SYS_BR)) {
            sendToEmitter("<br/>");
        }
    }

    private void sendToEmitter(String msg) {
        //不要递归调用
        // log("发送消息", msg, AiAppLogEnums.Info);
        toClientMsgBacks.add(msg);
        //无头（同步）运行：未建立 SSE，只备份文本，不推送、不抛错（headless 是正式支持的运行形态）
        if (emitter == null) {
            return;
        }
        msg = LlmEmetMsgUtils.formatMsg(msg);
        doSend(SseEmitter.event()
                .name("message")
                .data(msg));
    }

    private void doSend(SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (Exception e) {
            try {
                if (isClientAbort(e)) {
                    // 客户端（浏览器）中途断开 SSE（关闭、跳转、停止生成），这是正常现象。
                    // 必须用 complete() 正常结束，而不是 completeWithError(e)：后者会触发一次
                    // Servlet 异步 ERROR dispatch，Tomcat 随即以 ERROR 打印完整堆栈
                    // （"Servlet.service() ... threw exception ... 你的主机中的软件中止了一个已建立的连接"），
                    // 即使上层最终吞掉异常，容器这行日志已经打出。
                    log.debug("客户端中止 AI 流连接（正常）：{}", e.toString());
                    emitter.complete();
                    // 关键：对 Ollama/PlexPt 这类“HTTP 读循环在独立线程”的异步客户端，
                    // emitter.send() 抛异常的线程就是它们的回调线程，异常向上冒泡会被 SDK 吞掉，
                    // 无法关闭到模型的连接。这里显式取消 token，由模型客户端的 onCancel 回调关连接、停生成。
                    cancellationToken.cancel();
                } else {
                    // 真正的服务端错误。SSE 一旦开始发送，响应即已提交，此时 completeWithError 会触发一次
                    // Servlet ERROR dispatch 到 /error（响应已提交，错误页无法写入，只会在容器侧刷出
                    // "response is already committed" 堆栈）。用 complete() 正常结束流即可。
                    log.warn("AI 流发送失败，结束连接：{}", e.getMessage());
                    emitter.complete();
                }
            } catch (Exception e1) {
                log.warn(e1.getMessage());
            }
            throw new CloseTalkException(e.getMessage());
        }
    }

    /**
     * 判断是否为客户端中途断开（Tomcat ClientAbortException / Connection reset / Broken pipe）。
     * 统一委托 {@link ClientAbortUtils}（消除多处重复实现）。
     */
    private static boolean isClientAbort(Throwable ex) {
        return ClientAbortUtils.isClientAbort(ex);
    }


    /**
     * 关闭emitter
     */
    public void close() {
        if (emitter != null) {
            try {
                emitter.complete(); // 完成流（会触发 onCompletion，进而移除活动登记、取消 token）
            } catch (Exception e) {
                log.debug("关闭 AI 流时发生异常（可忽略）：{}", e.getMessage());
            }
        }
        // 兜底：确保即使 emitter 回调未触发，活动登记也被清理、模型生成被取消
        ACTIVE_RUNS.remove(id);
        cancellationToken.cancel();
    }

    public void setParas(String contextKey, Object val) {
        AiAppValsEnum en = safeValueOf(contextKey);
        if (val == null) {
            // ConcurrentHashMap 不接受 null 值；null 语义等价于"无此变量"，移除即可
            this.paras.remove(en);
            return;
        }
        this.paras.put(en, val);
    }

    public boolean getParasBoolean(String contextKey, boolean defaultVal) {
        AiAppValsEnum en = safeValueOf(contextKey);
        Object val = this.paras.get(en);
        if (val == null) {
            return defaultVal;
        }
        return val.toString().equalsIgnoreCase("true");
    }

    public String getParaString(String contextKey) {
        AiAppValsEnum en = safeValueOf(contextKey);
        Object val = this.paras.get(en);
        return val == null ? null : val.toString();
    }

    public List<SkcChunkIndexDoc> getParaQuoteDocs(String contextKey) {
        if (this.paras.get(safeValueOf(contextKey)) == null) {
            return List.of();
        }
        return (List<SkcChunkIndexDoc>) this.paras.get(safeValueOf(contextKey));
    }


    private static AiAppValsEnum safeValueOf(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("枚举名不能为空");
        }
        String cleanName = name.trim();

        // 1. 先尝试精确匹配（保持兼容性）
        try {
            return AiAppValsEnum.valueOf(cleanName);
        } catch (IllegalArgumentException ignored) {
            // 继续尝试宽松匹配
        }

        // 2. 忽略大小写匹配
        for (AiAppValsEnum candidate : AiAppValsEnum.values()) {
            if (candidate.name().equalsIgnoreCase(cleanName)) {
                return candidate;
            }
        }

        // 3. 匹配失败，报错
        String validNames = Arrays.stream(AiAppValsEnum.values())
                .map(Enum::name)
                .collect(Collectors.joining(", "));
        throw new IllegalArgumentException(
                "无效的上下文变量名: '" + name + "'. 可选值（不区分大小写）: [" + validNames + "]"
        );
    }


    public List<SkcAiHistoryMsg> getParaHisMsgs(String key) {
        if (this.paras.get(safeValueOf(key)) == null) {
            return List.of();
        }
        return (List<SkcAiHistoryMsg>) this.paras.get(safeValueOf(key));
    }
}
