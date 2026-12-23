package org.farm2.aiflow.app.component.impl;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.PartialResponse;
import dev.langchain4j.model.chat.response.PartialResponseContext;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.chat.response.StreamingHandle;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.AgentChatModelFactory;
import org.farm2.aiflow.app.agent.AgentModelErrorClassifier;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.aiflow.app.agent.tool.AgentToolRegistrar;
import org.farm2.aiflow.app.component.enums.AiAppMsgTypeEnum;
import org.farm2.aiflow.app.component.enums.AiAppValsEnum;
import org.farm2.aiflow.app.component.inter.FarmAppComponentInter;
import org.farm2.aiflow.app.component.utils.AppComponentUtils;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.paras.enums.JsonParamFieldType;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.app.paras.model.JsonParamOption;
import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.base.web.Farm2BeanFactory;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.llm.service.impl.LlmClientServiceImpl;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 智能体对话节点（{@code APPCOM-AGENT-TALK}）：组件内部跑"流式工具调用循环"——
 * LLM 判断意图 → 调用注册的业务工具（{@link AgentToolRegistrar}）→ 拿结果组织回答。
 * 引擎线性推进模型零改动，循环全部封装在本组件 {@link #run} 内。
 *
 * <p>核心机制（设计见 docs/4-阶段档案/archive/第一期/详细设计/智能体Agent/M1-Agent节点方案设计.md 第六节）：
 * <ul>
 *   <li><b>异步同步化</b>：LangChain4j 流式回调跑在 HTTP 客户端线程，每轮用 CountDownLatch
 *       等本轮完成，onError 回传引擎线程重抛（防异常被回调线程吞掉）；</li>
 *   <li><b>推送串行化</b>：组件内所有 sendToClientMsg 共用 {@link #pushLock}（回调线程推正文、
 *       引擎线程推工具信息存在时序交叠，toClientMsgBacks 是普通 ArrayList 有竞态）；</li>
 *   <li><b>消息历史硬约束</b>：aiMessage 原样入史 + 全部 ToolExecutionResultMessage 按序配对
 *       （缺一下一轮 400）；一轮多个并行工具请求逐一执行（Qwen 实测会产出并行调用）；</li>
 *   <li><b>取消</b>：轮间 {@code throwIfCancelled}（CancelledException 继承 CloseTalkException，
 *       走 isClientAbort 静默返回）；推送失败（客户端断开）同样经 onError → isClientAbort 中断；</li>
 *   <li><b>tools_fallback</b>：模型不支持工具（{@link AgentModelErrorClassifier} 判定）时，
 *       开关开=摘工具降级纯对话一轮并提示，开关关=抛中文明确异常；</li>
 *   <li><b>兜底轮</b>：超轮数/超预算 → 保留工具清单 + system 强指令，模型仍发工具请求则忽略不执行
 *       （不摘工具——Qwen 对"历史含 tool 消息但请求不带 tools"有协议坑）。</li>
 * </ul>
 */
@Slf4j
public class FarmAppComponentAgentImpl implements FarmAppComponentInter {

    /** 工具调用信息展示截断（仅 SYS_MSG 展示层；结果给模型看全文，给用户只看预览，防参考资料刷屏） */
    private static final int MAX_TOOL_SHOW_CHARS = 80;
    /** 工具结果回灌模型上限（防超长上下文，与展示截断是两个层级） */
    private static final int MAX_TOOL_RESULT_CHARS = 8000;
    /** 单轮流式等待上限兜底（readTimeout 90s 之外的第二道保险） */
    private static final long ROUND_AWAIT_SECONDS = 150;
    /** 循环绝对防线（防逻辑错误死循环；正常路径 max_tool_rounds+2 轮内必出结果） */
    private static final int ABSOLUTE_MAX_ROUNDS = 20;

    /**
     * 推送串行化锁（防御性双保险：latch 已使两轮之间回调线程终止、天然互斥；
     * 本锁兜住"超时泄漏的僵尸回调"与引擎线程推送的交叠——组件每次节点执行都重建，实例锁即本轮执行级）
     */
    private final Object pushLock = new Object();

    /**
     * 内置默认系统提示词（用户可在节点参数中覆盖）。
     * v3（2026-10-17 联调定稿）："第一动作铁律 + 禁止模仿历史回答"——实证有历史时
     * 模型易参照历史回答风格直接编造数字（M2 联调记录见 M2 方案文档）。
     */
    private static final String DEFAULT_SYS_PROMPT = """
            你是 SPL 智能绩效闭环系统的智能助手，可以调用工具查询系统数据与知识库后作答。

            【第一动作铁律】
            - 收到涉及系统数据的问题（人数、名单、状态分布、机构、合同、生日、档案、制度知识等）后，你的第一个动作必须是调用相应工具，拿到工具返回后才能组织回答。
            - 禁止以下行为（这是编造）：因为历史消息里回答过类似问题，就参照上一条回答的格式直接写出新的数字或名单。追问（如"其中X呢""那Y呢"）同样是全新问题，必须先调工具。
            - 回答中的每一个数字、名单、日期，都必须来自本轮工具的实际返回；本轮未调用工具时，不得输出任何具体数字或名单。
            - 工具未覆盖的问题，用自身知识回答，并明确说明"该数据暂未接入系统查询"。

            【口径要求】
            - 工具返回结果中的口径说明（统计时点、统计范围、排除项）必须原样转述给用户。
            - 若工具返回"暂时不可用"，如实告知用户，不得虚构查询结果。

            【回答要求】
            - 使用简体中文，简明扼要；先给结论，再给依据。
            """;

    @Override
    public String getTitle() {
        return "智能体对话";
    }

    @Override
    public String getModelKey() {
        return "APPCOM-AGENT-TALK";
    }

    @Override
    public String getDescription() {
        return "智能体对话：模型自主调用已注册的业务工具（知识检索/数据查询）组合完成回答；"
                + "工具调用过程经灰体思考消息展示，正文流式推送";
    }

    @Override
    public void run(Map<String, Object> params, AiAppRunnerContext context) {
        context.log(getTitle(), "---组件开始---", AiAppLogEnums.Debug);
        try {
            // ============ 1. 读取 & 校验参数 ============
            String llmClientId = requireNonBlank(params, "llm_client_id");
            String sysPrompt = StringUtils.defaultIfBlank(
                    (String) params.get("sys_prompt"), DEFAULT_SYS_PROMPT);
            String query = AppComponentUtils.insertParas(
                    StringUtils.defaultString((String) params.get("query")), context);
            if (StringUtils.isBlank(query)) {
                throw new IllegalArgumentException("参数 'query' 模板替换后为空");
            }
            String outputVar = requireNonBlank(params, "output_var_name");
            int maxToolRounds = clamp(toInt(params.get("max_tool_rounds"), 5), 1, 10);
            // SSE emitter 总闸门 300s，节点预算收敛在闸门内才有意义
            int timeoutSeconds = clamp(toInt(params.get("timeout_seconds"), 120), 10, 280);
            boolean showThinking = toBool(params.get("show_thinking"), true);
            boolean toolsFallback = toBool(params.get("tools_fallback"), true);
            int historyRounds = clamp(toInt(params.get("history_rounds"), 5), 0, 10);

            // ============ 2. 解析模型客户端（AUTO 允许但告警） ============
            LlmClient llmClient = resolveLlmClient(llmClientId, context);
            StreamingChatModel model = AgentChatModelFactory.create(llmClient);
            context.log("Agent 模型", llmClient.getModelkey() + "（" + llmClient.getName() + "）", AiAppLogEnums.Info);

            // ============ 3. 收集工具清单（Registrar 启动期已校验+缓存） ============
            AgentToolRegistrar registrar =
                    (AgentToolRegistrar) Farm2BeanFactory.getBean(AgentToolRegistrar.class);
            // 过滤次序（方案 M2 §三）：visibleActionKey 权限点 → enabled_tools 节点复选交集
            List<ToolSpecification> tools = filterVisibleTools(registrar, context);
            tools = filterEnabledTools(tools, parseEnabledTools(params.get("enabled_tools")), context);
            context.log("Agent 工具", "可用工具 " + tools.size() + " 个", AiAppLogEnums.Debug);

            // ============ 4. 组装消息 & 流式工具循环 ============
            List<ChatMessage> messages = new ArrayList<>();
            messages.add(SystemMessage.from(AppComponentUtils.insertParas(sysPrompt, context)));
            // 追问支持：system 之后、当前提问之前，按时间序插入最近 N 轮历史问答对
            int beforeHistory = messages.size();
            appendHistoryMessages(messages, context.getHisMsgs(), historyRounds);
            if (messages.size() > beforeHistory) {
                // 历史后的"当前轮纪律提醒"（联调实证：有历史时模型容易模仿历史回答风格直接给数字——
                // 近因位置的一条 system 提醒可显著抑制；无历史入史不加，保持 M1 行为）
                messages.add(SystemMessage.from("【本轮要求】以上是历史对话，仅供参考上下文。"
                        + "回答当前问题时仍须严格执行工具使用纪律：涉及系统数据必须先调用工具，"
                        + "不得参照历史回答的内容或风格直接给出数字、名单、日期。"));
            }
            messages.add(UserMessage.from(query));

            String answer = runToolLoop(model, llmClient.getModelkey(), registrar, tools, messages,
                    maxToolRounds, timeoutSeconds, showThinking, toolsFallback, context);

            // ============ 5. 写输出变量（NONE=不写） ============
            if (!"NONE".equals(outputVar)) {
                context.setParas(outputVar, answer);
            }
            context.log(getTitle(), "---组件结束---", AiAppLogEnums.Debug);
        } catch (Exception e) {
            if (AppComponentUtils.isClientAbort(e)) {
                // 客户端断开/用户停止（CancelledException 继承 CloseTalkException）：正常路径，静默返回
                log.debug("客户端中止 Agent 流（正常）：{}", e.getMessage());
                return;
            }
            log.error("Agent 节点执行失败", e);
            String errMsg = StringUtils.defaultString(e.getMessage(), "未知错误");
            try {
                context.log(getModelKey(), errMsg, AiAppLogEnums.Error);
            } catch (Exception ignore) {
                // emitter 已断开等场景，忽略
            }
            try {
                // 用户端只推通用文案（模型端点 URL/状态码等细节不外发，细节在 context.log/log.error）
                context.sendToClientMsg("Agent 节点执行失败，请稍后重试或联系管理员查看运行日志",
                        AiAppMsgTypeEnum.SYS_MSG);
            } catch (Exception ignore) {
                // 同上
            }
            throw new RuntimeException("Agent 节点执行失败: " + errMsg, e);
        }
    }

    // ============================== 历史消息 ==============================

    /** 历史消息单条截断上限（防历史长答案撑爆上下文） */
    private static final int MAX_HISTORY_CHARS = 2000;

    /**
     * 把历史问答对按时间序追加进消息列表（追问支持）。
     *
     * <p>历史由引擎在 creattalk 时按前端传入的 historyIds 加载进上下文
     * （用户问 / 本组件写入 MSG_BACK_MSG 的末轮答案正文，语义干净）；
     * 只保留最近 maxRounds 轮，空问答对跳过，单条截断 {@link #MAX_HISTORY_CHARS} 字。
     * 包可见以便单测。
     */
    static void appendHistoryMessages(List<ChatMessage> messages, List<AiMsgDto> hisMsgs, int maxRounds) {
        if (messages == null || hisMsgs == null || hisMsgs.isEmpty() || maxRounds <= 0) {
            return;
        }
        List<AiMsgDto> recent = hisMsgs.size() > maxRounds
                ? hisMsgs.subList(hisMsgs.size() - maxRounds, hisMsgs.size()) : hisMsgs;
        for (AiMsgDto his : recent) {
            if (his == null) {
                continue;
            }
            // 单边空白整对跳过（与上游 setHistoryMsgs 口径一致）：
            // 不成对的历史（AiMessage 紧跟 SystemMessage、连续同角色）会让部分厂商 400 或答非所问
            if (StringUtils.isBlank(his.getUserMsg()) || StringUtils.isBlank(his.getBackMsg())) {
                continue;
            }
            messages.add(UserMessage.from(truncate(his.getUserMsg(), MAX_HISTORY_CHARS)));
            messages.add(AiMessage.from(truncate(his.getBackMsg(), MAX_HISTORY_CHARS)));
        }
    }

    // ============================== 流式工具循环 ==============================

    /**
     * 手写流式工具循环（结构即方案第六节伪代码）。返回末轮答案正文。
     * 包可见：供单测以脚本化假模型驱动循环（run() 的 Spring 取Bean部分不进单测）。
     */
    String runToolLoop(StreamingChatModel model, String modelKey, AgentToolRegistrar registrar,
                               List<ToolSpecification> tools, List<ChatMessage> messages,
                               int maxToolRounds, int timeoutSeconds, boolean showThinking,
                               boolean toolsFallback, AiAppRunnerContext context) {
        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        boolean downgraded = false;   // tools_fallback 已触发（摘工具降级，只此一次）
        boolean emptyRetried = false; // 空响应已重试过一次
        String finalizeNote = null;   // 非空=已进入收尾轮（超轮数/超预算）
        int totalToolCalls = 0;
        // 全程同一工具上下文：请求级属性缓存（M2 权限视野快照）随循环生命周期复用
        AiAgentToolContext toolContext = new AiAgentToolContext(context.getCurrentUser(), context);
        // 执行侧允许集 = 下发模型的工具清单（即 enabled_tools ∩ visibleActionKey 过滤结果）——
        // 防提示注入/幻觉按名调用被禁工具（模型只能看到清单内工具，但请求本身不可信）
        java.util.Set<String> allowedToolNames = new java.util.HashSet<>();
        for (ToolSpecification spec : tools) {
            allowedToolNames.add(spec.name());
        }

        for (int round = 1; ; round++) {
            if (round > ABSOLUTE_MAX_ROUNDS) {
                throw new RuntimeException("Agent 循环超过绝对轮数防线（" + ABSOLUTE_MAX_ROUNDS + "），异常终止");
            }
            // 轮间取消检查（用户停止/前端断开/超时闸门 → CancelledException → isClientAbort 静默返回）
            context.getCancellationToken().throwIfCancelled();

            // 收尾轮判定：超工具轮数 或 超时间预算（保留工具清单 + 强指令，拍板项 6）
            boolean lastChance = finalizeNote != null;
            if (!lastChance) {
                if (round > maxToolRounds) {
                    finalizeNote = "已达工具调用上限（" + maxToolRounds + " 轮）";
                } else if (System.currentTimeMillis() > deadline) {
                    finalizeNote = "已到达节点时间预算（" + timeoutSeconds + " 秒）";
                }
                if (finalizeNote != null) {
                    lastChance = true;
                    messages.add(SystemMessage.from("立即基于已有信息直接作答，禁止再调用任何工具。"));
                    context.log(getTitle(), finalizeNote + "，强制进入收尾轮", AiAppLogEnums.Warn);
                }
            }

            // ---- 单轮流式执行（异步同步化） ----
            List<ToolSpecification> roundTools = downgraded ? List.of() : tools;
            ChatResponse resp;
            try {
                resp = runOneRound(model, messages, roundTools, context);
            } catch (Exception e) {
                // tools_fallback：模型不支持工具调用（拍板项 7）——开=摘工具降级纯对话，关=中文明确异常
                if (!downgraded && !roundTools.isEmpty()
                        && AgentModelErrorClassifier.isToolsNotSupported(e)) {
                    if (!toolsFallback) {
                        throw new RuntimeException(
                                "该模型不支持工具调用（model=" + modelKey + "），"
                                        + "请显式指定工具型模型，或在节点参数中开启“模型不支持工具时降级”", e);
                    }
                    downgraded = true;
                    context.log(getTitle(), "模型不支持工具调用，已降级为纯对话模式（model="
                            + modelKey + "）", AiAppLogEnums.Warn);
                    pushSysMsg(context, "当前模型不支持工具调用，已切换纯对话模式");
                    continue;
                }
                throw e;
            }

            // finishReason=LENGTH（max_tokens 截断）预警
            if (resp.finishReason() != null && "LENGTH".equals(resp.finishReason().name())) {
                context.log(getTitle(), "本轮响应被 max_tokens 截断", AiAppLogEnums.Warn);
                pushSysMsg(context, "提示：本轮回答因长度限制可能被截断");
            }
            if (resp.tokenUsage() != null) {
                context.log("Agent token", "第 " + round + " 轮：" + resp.tokenUsage(), AiAppLogEnums.Debug);
            }

            AiMessage aiMsg = resp.aiMessage();
            boolean hasToolReqs = aiMsg != null && aiMsg.hasToolExecutionRequests();

            // ---- 工具调用轮（收尾轮忽略工具请求） ----
            if (hasToolReqs && !lastChance) {
                messages.add(aiMsg); // 原样入史（不拆文本与工具请求）
                for (ToolExecutionRequest req : aiMsg.toolExecutionRequests()) {
                    context.getCancellationToken().throwIfCancelled();
                    totalToolCalls++;
                    String result;
                    if (!allowedToolNames.contains(req.name())) {
                        // 执行侧二次校验（M2 评审 M1）：未在本节点 enabled∩visible 集内 → 不执行，回灌统一文案
                        context.log(req.name(), "模型请求了未在本节点启用的工具，已拦截", AiAppLogEnums.Warn);
                        result = "该工具未在本节点配置（" + req.name() + "）。"
                                + "请基于已有信息作答，或如实告知用户该查询暂不支持。";
                    } else {
                        // runner 线程执行（绝不在回调线程——权限 ThreadLocal 链路）
                        result = executeToolSafely(req, registrar, context, toolContext);
                    }
                    if (showThinking) {
                        // 用户可见文案用工具登记的中文 displayName；原始 key 仅留调试轨迹，不显示在聊天区
                        AiAgentTool tool = registrar.getTool(req.name());
                        String displayName = tool == null
                                ? req.name()
                                : StringUtils.defaultIfBlank(tool.displayName(), req.name());
                        context.log("Agent 工具", "调用 " + req.name(), AiAppLogEnums.Debug);
                        pushSysMsg(context, buildToolThinkingMessage(displayName, req.arguments()));
                    }
                    // 全部配对（含失败占位），缺一下一轮 400
                    messages.add(ToolExecutionResultMessage.from(req, result));
                }
                continue;
            }

            String roundText = aiMsg == null ? null : aiMsg.text();

            // ---- 收尾轮：忽略工具请求，强制作答 ----
            if (lastChance) {
                if (hasToolReqs) {
                    context.log(getTitle(), "收尾轮模型仍请求工具，按约定忽略不执行", AiAppLogEnums.Warn);
                }
                if (StringUtils.isNotBlank(roundText)) {
                    return roundText;
                }
                return "（" + finalizeNote + "）抱歉，未能在限定轮数/时间内完成完整查询，"
                        + "请缩小问题范围或稍后重试。";
            }

            // ---- 空响应护栏：重试一次，仍空则明确失败 ----
            if (StringUtils.isBlank(roundText)) {
                if (!emptyRetried) {
                    emptyRetried = true;
                    context.log(getTitle(), "本轮响应为空，重试一次", AiAppLogEnums.Warn);
                    continue;
                }
                throw new RuntimeException("模型连续返回空响应（model=" + modelKey + "），请检查模型配置");
            }

            context.log("Agent 循环", "共 " + round + " 轮，工具调用 " + totalToolCalls + " 次", AiAppLogEnums.Info);
            return roundText;
        }
    }

    /**
     * 单轮流式调用：正文增量即时推 USER_MSG；latch 等本轮完成；错误回传重抛。
     */
    private ChatResponse runOneRound(StreamingChatModel model, List<ChatMessage> messages,
                                     List<ToolSpecification> tools, AiAppRunnerContext context) {
        ChatRequest.Builder reqBuilder = ChatRequest.builder().messages(messages);
        if (!tools.isEmpty()) {
            // 一轮多个并行工具请求本组件已支持（全部配对），无需 parallelToolCalls=false
            reqBuilder.toolSpecifications(tools);
        }
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ChatResponse> completeRef = new AtomicReference<>();
        AtomicReference<Throwable> errRef = new AtomicReference<>();
        // 本轮底层流句柄：首帧拿到后注册进 CancellationToken——用户停止/断开即 cancel 流、
        // 立即停 token 消耗（手搓客户端同款机制）；latch 超时分支同样经它关流，防僵尸回调泄漏
        AtomicReference<StreamingHandle> streamHandleRef = new AtomicReference<>();

        model.chat(reqBuilder.build(), new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(PartialResponse partialResponse, PartialResponseContext partialContext) {
                if (streamHandleRef.get() == null && partialContext != null
                        && partialContext.streamingHandle() != null
                        && streamHandleRef.compareAndSet(null, partialContext.streamingHandle())) {
                    StreamingHandle handle = streamHandleRef.get();
                    context.getCancellationToken().onCancel(handle::cancel);
                }
                pushDelta(partialResponse == null ? null : partialResponse.text(), context);
            }

            @Override
            public void onPartialResponse(String partialResponse) {
                // 兜底：个别实现若直调单参回调，正文不丢（无句柄可接，接受单轮内不可取消）
                pushDelta(partialResponse, context);
            }

            @Override
            public void onCompleteResponse(ChatResponse completeResponse) {
                completeRef.set(completeResponse);
                latch.countDown();
            }

            @Override
            public void onError(Throwable error) {
                errRef.set(error);
                latch.countDown();
            }
        });

        try {
            if (!latch.await(ROUND_AWAIT_SECONDS, TimeUnit.SECONDS)) {
                cancelStreamQuietly(streamHandleRef.get());
                throw new RuntimeException("单轮模型调用等待超时（" + ROUND_AWAIT_SECONDS + " 秒）");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            cancelStreamQuietly(streamHandleRef.get());
            throw new RuntimeException("Agent 单轮等待被中断", e);
        }
        if (errRef.get() != null) {
            Throwable err = errRef.get();
            if (err instanceof RuntimeException re) {
                throw re;
            }
            throw new RuntimeException("模型调用失败：" + err.getMessage(), err);
        }
        return completeRef.get();
    }

    /** 正文增量推送（串行化锁内；推送失败=客户端断开，CloseTalkException 冒泡给框架转 onError） */
    private void pushDelta(String delta, AiAppRunnerContext context) {
        if (StringUtils.isEmpty(delta)) {
            return;
        }
        synchronized (pushLock) {
            context.sendToClientMsg(delta, AiAppMsgTypeEnum.USER_MSG);
        }
    }

    private static void cancelStreamQuietly(StreamingHandle handle) {
        if (handle == null) {
            return;
        }
        try {
            handle.cancel();
        } catch (Exception ignore) {
            // 关流失败不影响主流程
        }
    }

    // ============================== 工具执行 ==============================

    /**
     * 工具安全执行：异常不炸流程——回灌统一文案（不泄露 SQL/类名），细节 log+context.log 留痕；
     * 结果超上限截断（防超长上下文）。
     */
    private String executeToolSafely(ToolExecutionRequest req, AgentToolRegistrar registrar,
                                     AiAppRunnerContext context, AiAgentToolContext toolContext) {
        AiAgentTool tool = registrar.getTool(req.name());
        if (tool == null) {
            context.log(req.name(), "模型请求了未注册的工具", AiAppLogEnums.Error);
            return "工具暂时不可用（系统未提供名为 " + req.name() + " 的工具）。"
                    + "请基于已有信息作答，或如实告知用户该查询暂不支持。";
        }
        long t0 = System.currentTimeMillis();
        try {
            String result = tool.execute(req.arguments(), toolContext);
            context.log("Agent 工具", req.name() + " 执行完成，耗时="
                    + (System.currentTimeMillis() - t0) + "ms", AiAppLogEnums.Debug);
            if (StringUtils.isBlank(result)) {
                return "工具执行完成但未返回内容。请基于已有信息作答。";
            }
            if (result.length() > MAX_TOOL_RESULT_CHARS) {
                return result.substring(0, MAX_TOOL_RESULT_CHARS) + "……（结果过长已截断）";
            }
            return result;
        } catch (Exception e) {
            log.error("Agent 工具执行失败: {}", req.name(), e);
            try {
                // 调试通道只记工具名+异常类名（原始 message 可能含 SQL/表名，完整堆栈留 log.error）
                context.log(req.name(), "工具执行失败: " + e.getClass().getSimpleName(), AiAppLogEnums.Error);
            } catch (Exception ignore) {
                // emitter 断开等场景，忽略
            }
            return "工具暂时不可用，请基于已有信息作答或如实告知用户。";
        }
    }

    // ============================== 模型客户端解析 ==============================

    private LlmClient resolveLlmClient(String llmClientId, AiAppRunnerContext context) {
        LlmClientServiceInter llmClientService =
                (LlmClientServiceInter) Farm2BeanFactory.getBean(LlmClientServiceImpl.class);
        if ("AUTO".equals(llmClientId)) {
            // M2 起 AUTO 收敛为"支持工具调用"（TOOLABLE=1）的客户端，M1 的"AUTO 可能不支持" Warn 撤除
            LlmClient client = llmClientService.getAutoToolableClient(true);
            if (client == null) {
                throw new IllegalArgumentException(
                        "AUTO 自动选型未找到支持工具调用的对话模型客户端，"
                                + "请在「模型接口管理」将所用客户端标记为支持工具调用（TOOLABLE=1）");
            }
            return client;
        }
        LlmClient client = llmClientService.getLlmClientById(llmClientId);
        if (client == null) {
            throw new IllegalArgumentException("模型客户端不存在：" + llmClientId);
        }
        // 防线（评审 M3）：显式指定未标记工具能力的客户端 → Warn 放行（工厂无法区分 AUTO/显式，判断只能放这里）
        if (!"1".equals(client.getToolable())) {
            context.log(getTitle(), "显式指定的客户端未标记支持工具调用（TOOLABLE=0，model="
                    + client.getModelkey() + "），仍按配置放行——若模型实际不支持将触发降级或明确报错",
                    AiAppLogEnums.Warn);
        }
        return client;
    }

    // ============================== 工具清单过滤（M2 R1/R2） ==============================

    /**
     * visibleActionKey 权限点过滤：工具声明了权限点而当前用户不持有 → 不下发模型。
     * 权限判定走 farm2-auth 的 ActionPermissionFace（实现=farm2-main FarmActionCheck；
     * farm2-ai 不依赖 farm2-main，故不直接用 FarmActionCheck）。
     */
    private List<ToolSpecification> filterVisibleTools(AgentToolRegistrar registrar,
                                                       AiAppRunnerContext context) {
        List<ToolSpecification> visible = new ArrayList<>();
        ActionPermissionFace actionPermission = null; // 懒加载：全部工具公开时不取 Bean
        for (ToolSpecification spec : registrar.getToolSpecifications()) {
            AiAgentTool tool = registrar.getTool(spec.name());
            String actionKey = tool == null ? null : tool.visibleActionKey();
            if (StringUtils.isNotBlank(actionKey)) {
                if (actionPermission == null) {
                    actionPermission = (ActionPermissionFace) Farm2BeanFactory.getBean(ActionPermissionFace.class);
                }
                if (actionPermission == null || !actionPermission.has(actionKey)) {
                    context.log("Agent 工具", spec.name() + " 需权限点 " + actionKey
                            + "，当前用户不可见，已过滤", AiAppLogEnums.Debug);
                    continue;
                }
            }
            visible.add(spec);
        }
        return visible;
    }

    /**
     * enabled_tools 节点复选交集：enabled=null 表示全量（五态归一，见 {@link #parseEnabledTools}）；
     * 非空则只保留勾选项（新注册工具对"全量"存量配置自动可用，对显式勾选配置默认不可用）。
     */
    private List<ToolSpecification> filterEnabledTools(List<ToolSpecification> tools,
                                                       java.util.Set<String> enabled,
                                                       AiAppRunnerContext context) {
        if (enabled == null) {
            return tools;
        }
        List<ToolSpecification> kept = new ArrayList<>();
        for (ToolSpecification spec : tools) {
            if (enabled.contains(spec.name())) {
                kept.add(spec);
            } else {
                context.log("Agent 工具", spec.name() + " 未在本节点勾选，已过滤", AiAppLogEnums.Debug);
            }
        }
        return kept;
    }

    /**
     * enabled_tools 五态归一（终审修订）：null / 空串 / 空数组 / 缺键 / 仅空白项（如 [""]——
     * JS {@code "".split(',')} 产出含一个空串的非空数组）一律视为<b>全量</b>（返回 null）；
     * 过滤空白项后的非空集合 = 仅勾选项。
     * 兼容三种载荷形态：List（CHECKBOX 存 JSON 数组的正常形态）/ JSON 数组字符串 / 单值字符串。
     * 包可见以便单测。
     */
    static java.util.Set<String> parseEnabledTools(Object raw) {
        List<String> items = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object o : list) {
                items.add(o == null ? "" : o.toString());
            }
        } else if (raw != null) {
            String s = raw.toString().trim();
            if (s.startsWith("[")) {
                try { // 字符串形态的 JSON 数组兜底解析；解析失败宽容降级为全量
                    com.fasterxml.jackson.databind.JsonNode array =
                            new com.fasterxml.jackson.databind.ObjectMapper().readTree(s);
                    if (array.isArray()) {
                        array.forEach(node -> items.add(node.isTextual() ? node.asText() : ""));
                    }
                } catch (Exception e) {
                    // 审查 N2：配置损坏静默 fail-open 无痕迹，留 warn（值为管理员节点配置，风险可接受）
                    log.warn("Agent 节点 enabled_tools 解析失败，按全量放行: {}", s);
                    return null;
                }
            } else {
                items.add(s);
            }
        }
        java.util.Set<String> enabled = new java.util.LinkedHashSet<>();
        for (String item : items) {
            if (StringUtils.isNotBlank(item)) {
                enabled.add(item.trim());
            }
        }
        return enabled.isEmpty() ? null : enabled;
    }

    // ============================== 推送与参数工具 ==============================

    /** SYS_MSG 灰体推送（串行化锁内，与回调线程推正文互斥） */
    private void pushSysMsg(AiAppRunnerContext context, String msg) {
        synchronized (pushLock) {
            context.sendToClientMsg(msg, AiAppMsgTypeEnum.SYS_MSG);
            context.sendToClientMsg(AiAppMsgTypeEnum.SYS_BR);
        }
    }

    /**
     * 用户可见的工具调用提示：只显示中文名；入参非空才显示，结果摘要不进聊天区
     * （结果仍通过 ToolExecutionResultMessage 回灌模型）。
     */
    static String buildToolThinkingMessage(String displayName, String arguments) {
        StringBuilder text = new StringBuilder("调用工具：").append(displayName);
        if (hasToolArguments(arguments)) {
            text.append("\n入参：").append(truncate(arguments, MAX_TOOL_SHOW_CHARS));
        }
        return text.toString();
    }

    /** 空白、null 字面量、空 JSON 对象均视为无入参（模型常给无参工具传 {}）。 */
    private static boolean hasToolArguments(String arguments) {
        if (StringUtils.isBlank(arguments)) {
            return false;
        }
        String trimmed = arguments.trim().replaceAll("\\s+", "");
        return !"{}".equals(trimmed) && !"null".equalsIgnoreCase(trimmed);
    }

    private static String requireNonBlank(Map<String, Object> params, String key) {
        Object v = params.get(key);
        String s = v == null ? null : v.toString();
        if (StringUtils.isBlank(s)) {
            throw new IllegalArgumentException("参数 '" + key + "' 不能为空");
        }
        return s;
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

    // ============================== 参数表单定义 ==============================

    /**
     * enabled_tools 复选参数（M2 R2）。硬约束：getParams 必须廉价、无副作用、无 Spring 可安全返回——
     * 它在运行期每次节点流转都会执行，且在无 Spring 的单测环境被调；选项构建失败降级为空 options
     * （运行期不读 options，run() 自取 Registrar；空 options 不影响五态语义="全量"）。
     * 默认值 ""（不能 null：运行期参数装配 toMap 对 null 值 NPE）且非必填（必填会拦死"空=全量"保存）。
     */
    private static JsonParamFieldModel buildEnabledToolsParam() {
        JsonParamFieldModel param = JsonParamFieldModel.getInstance("enabled_tools", "可用工具",
                JsonParamFieldType.CHECKBOX, "",
                "勾选本节点可调用的工具；全部勾选=全部工具可用（含未来新注册工具，保存时按全量落库）；"
                        + "取消部分勾选=仅勾选项可用").addRequired(false);
        // "空=全量"双向归一化仅本字段开启（审查 F1：quote_fields 等"空=默认集"字段不得映射）
        param.setEmptyMeansAll(true);
        param.setOptions(buildToolOptions());
        return param;
    }

    /**
     * 工具复选选项：label=工具名：短中文名（displayName，无则只有工具名），note=完整能力描述
     * （前端行尾 ⓘ 弹层展示），value=工具名；无 Spring 环境降级为空列表。
     * 描述全文只进 note（界面用），label 保持单行紧凑；模型的工具选型描述不受影响。
     */
    private static List<JsonParamOption> buildToolOptions() {
        try {
            AgentToolRegistrar registrar =
                    (AgentToolRegistrar) Farm2BeanFactory.getBean(AgentToolRegistrar.class);
            if (registrar == null) {
                return List.of();
            }
            List<JsonParamOption> options = new ArrayList<>();
            for (Map.Entry<String, AiAgentTool> entry : registrar.getToolsByName().entrySet()) {
                AiAgentTool tool = entry.getValue();
                // JsonParamOption 构造器会自动把 value 拼进 label（label:value），此处 label 已含工具名，
                // 用空参构造+setter 避免重复拼接
                JsonParamOption option = new JsonParamOption();
                String displayName = StringUtils.defaultString(tool.displayName());
                option.setLabel(entry.getKey() + (displayName.isEmpty() ? "" : "：" + displayName));
                option.setValue(entry.getKey());
                option.setNote(StringUtils.defaultString(tool.description(), null));
                options.add(option);
            }
            return options;
        } catch (Exception e) {
            return List.of(); // 无 Spring（单测/引擎预检）降级；运行期不读 options
        }
    }

    @Override
    public List<JsonParamFieldModel> getParams() {
        // 参照 FarmAppComponentDifyImpl 的写法；SELECT 默认值必须与 options 中某个 value 匹配
        return List.of(
                JsonParamFieldModel.getInstance("llm_client_id", "对话模型客户端",
                        JsonParamFieldType.CHAT_MODEL_LLM, "AUTO",
                        "Agent 需模型支持工具调用；AUTO 自动选型将告警提示，建议显式指定（如 Qwen/DeepSeek 对话型）"),
                JsonParamFieldModel.getInstance("sys_prompt", "系统提示词",
                        JsonParamFieldType.TEXTAREA, DEFAULT_SYS_PROMPT,
                        "角色设定 + 工具使用纪律 + 口径要求；留空则用内置默认"),
                buildEnabledToolsParam(),
                JsonParamFieldModel.getInstance("query", "用户提问",
                        JsonParamFieldType.TEXTAREA, "{{{MSG_FROM_USER}}}",
                        AiAppValsEnum.getHelpText()),
                JsonParamFieldModel.getInstance("output_var_name", "输出写入变量",
                        JsonParamFieldType.SELECT, AiAppValsEnum.MSG_BACK_MSG.getKey(),
                        AppComponentUtils.getAppContextVals()),
                JsonParamFieldModel.getInstance("max_tool_rounds", "工具循环上限(轮)",
                        JsonParamFieldType.NUMBER, 5,
                        "超过则强制模型基于已有信息收尾作答（1~10）").addRequired(false),
                JsonParamFieldModel.getInstance("history_rounds", "携带历史消息(轮)",
                        JsonParamFieldType.NUMBER, 5,
                        "追问支持：每次对话携带最近 N 轮历史问答（0=不带，1~10）；历史由前端会话自动传入")
                        .addRequired(false),
                JsonParamFieldModel.getInstance("timeout_seconds", "整节点时间预算(秒)",
                        JsonParamFieldType.NUMBER, 120,
                        "整节点总预算（轮间检查，非单轮超时）；超过约 300 秒会被会话总闸门先截断（10~280）")
                        .addRequired(false),
                JsonParamFieldModel.getInstance("show_thinking", "展示工具调用过程",
                        JsonParamFieldType.SWITCH, true,
                        "开启后把每次工具调用（工具名/入参/结果）经灰体思考消息推给用户").addRequired(false),
                JsonParamFieldModel.getInstance("tools_fallback", "模型不支持工具时降级",
                        JsonParamFieldType.SWITCH, true,
                        "开：自动摘除工具清单降级为纯对话并提示；关：直接报错“该模型不支持工具调用”")
                        .addRequired(false)
        );
    }
}
