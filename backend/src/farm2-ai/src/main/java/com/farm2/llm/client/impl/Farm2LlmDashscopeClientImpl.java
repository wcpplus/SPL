package com.farm2.llm.client.impl;

import com.alibaba.dashscope.aigc.generation.Generation;
import com.alibaba.dashscope.aigc.generation.GenerationParam;
import com.alibaba.dashscope.aigc.generation.GenerationResult;
import com.alibaba.dashscope.common.Message;
import com.alibaba.dashscope.common.Role;
import com.farm2.llm.client.CancellationToken;
import com.farm2.llm.client.exceptions.CancelledException;
import com.farm2.llm.client.handle.inter.Farm2LlmMessageHandleInter;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import io.reactivex.Flowable;
import io.reactivex.disposables.Disposable;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.domainx.LlmSendInfo;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.utils.LLmMsgPrinter;
import org.farm2.llm.utils.LlmClientImplUtils;
import org.farm2.tools.json.FarmJsons;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public class Farm2LlmDashscopeClientImpl implements Farm2LlmClientInter {

    private static final Logger log = LoggerFactory.getLogger(Farm2LlmDashscopeClientImpl.class);

    private LlmClient paras = null;

    static {
        LlmClientImplUtils.registImpl(
                LlmFuncKeyEnum.TALK,
                "阿里DS模型",
                "阿里云百炼官方Java编程语言的SDK",
                Farm2LlmDashscopeClientImpl.class
        );
    }

    @Override
    public String getName() {
        return "ALIYUN_DASHSCOPE_SDK";
    }

    @Override
    public Map<String, ParamConf> getNeedParams() {
        //SDK内部固定接入地址，无需配置baseUrl
        return Map.of(
                "apikey", ParamConf.optional(),
                "modelkey", ParamConf.required(),
                "tokensize", ParamConf.of("10000", true),
                "toolable", ParamConf.of("1", false)
        );
    }

    @Override
    public void init(LlmClient client) {
        this.paras = client;
    }

    @Override
    public int getTokenSize() {
        return paras != null ? paras.getTokensize() : 0;
    }

    @Override
    public LlmSendInfo sendMsg(AiTextPrompt msg, Farm2LlmMessageHandleInter handle, CancellationToken token) {
        if (paras == null) {
            throw new IllegalStateException("模型客户端未初始化，请先调用 init()");
        }
        final CancellationToken ct = token != null ? token : CancellationToken.NONE;

        List<Message> msgs = buildMessages(msg);

        // 可选：仅在调试时打印
        if (log.isDebugEnabled()) {
            log.debug("Sending messages to DashScope: {}", FarmJsons.toFormatJson(msgs));
        }
        // 或保留原打印（根据团队规范）
        // LLmMsgPrinter.println(FarmJsons.toFormatJson(msgs));

        // 用 subscribe + latch 替代 blockingForEach：拿到 Disposable 后可在取消时 dispose 上游，
        // 真正中断到模型的流（blockingForEach 无法从外部取消）。语义仍是同步阻塞，与既有调用方兼容。
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> errorRef = new AtomicReference<>();
        // 保证 onClosed 只回调一次：取消路径与正常完成路径都可能触发
        AtomicBoolean closed = new AtomicBoolean(false);
        AtomicBoolean inThinking = new AtomicBoolean(false);
        StringBuilder allReasoningText = new StringBuilder();
        StringBuilder allContentText = new StringBuilder();

        try {
            Generation gen = new Generation();
            GenerationParam.GenerationParamBuilder builder = GenerationParam.builder()
                    .apiKey(paras.getApikey())
                    .model(paras.getModelkey())
                    .messages(msgs);
            if (paras.getThinkable() != null && paras.getThinkable().equals("0")) {
                builder.enableThinking(false);
            }
            GenerationParam param = builder.build();
            Flowable<GenerationResult> result = gen.streamCall(param);

            Disposable disposable = result.subscribe(
                    message -> {
                        // 每个 chunk 到达时检查取消：已取消则放弃后续处理
                        if (ct.isCancelled()) {
                            return;
                        }
                        handleGenerationResult(message, handle, inThinking, allReasoningText, allContentText);
                    },
                    throwable -> {
                        errorRef.set(throwable);
                        done.countDown();
                    },
                    done::countDown
            );

            // 用户点停止：dispose 上游流并释放等待线程（dispose 不保证回调 onComplete/onError，
            // 因此这里显式 countDown，避免 latch 永久挂起）
            ct.onCancel(() -> {
                disposable.dispose();
                done.countDown();
            });

            done.await();

            // 取消优先于错误：即使 dispose 引发了底层 IO 异常，也按“正常停止”处理
            if (ct.isCancelled()) {
                // 取消是正常终止，必须幂等回调 onClosed：直接持有 SseEmitter 的调用方（如 /api/llmtest/stream）
                // 只有 onClosed 会 complete 关闭连接，否则 SSE 会挂到超时。closed 去重避免与正常 onComplete 重复。
                closeQuietly(handle, closed);
                throw new CancelledException("模型生成已被取消");
            }
            if (errorRef.get() != null) {
                Throwable e = errorRef.get();
                log.error("调用 DashScope 模型失败", e);
                handle.onError(e, e.getMessage());
                throw new RuntimeException("DashScope 调用异常: " + e.getMessage(), e);
            }

            closeQuietly(handle, closed);
            return new LlmSendInfo(FarmJsons.toFormatJson(msgs).length());

        } catch (CancelledException e) {
            throw e;
        } catch (Exception e) {
            log.error("调用 DashScope 模型失败", e);
            handle.onError(e, e.getMessage());
            // 可考虑包装为特定异常，如 LlmInvocationException
            throw new RuntimeException("DashScope 调用异常: " + e.getMessage(), e);
        }
    }

    /**
     * 取消/正常结束时的统一收尾：幂等地回调一次 {@link Farm2LlmMessageHandleInter#onClosed()}。
     *
     * <p>取消是“正常终止”而非错误，必须像正常完成一样回调 onClosed——否则直接持有 SseEmitter 的调用方
     * （如 /api/llmtest/stream）没有人 complete emitter，连接会挂到超时。对走 AiSyncUtils 的调用方也无害，
     * 其等待循环会自行检查 token 抛 CancelledException。
     */
    private static void closeQuietly(Farm2LlmMessageHandleInter handle, AtomicBoolean closed) {
        if (closed.compareAndSet(false, true)) {
            try {
                handle.onClosed();
            } catch (Exception ignored) {
                // 收尾回调失败不影响取消/结束流程
            }
        }
    }

    private List<Message> buildMessages(AiTextPrompt msg) {
        List<Message> msgs = new ArrayList<>();
        // System message
        if (msg.getSysTip() != null && !msg.getSysTip().trim().isEmpty()) {
            msgs.add(Message.builder()
                    .role(Role.SYSTEM.getValue())
                    .content(msg.getSysTip())
                    .build());
        }

        // History
        for (AiMsgDto smsg : msg.getHisMsgs()) {
            if (smsg.getUserMsg() != null) {
                msgs.add(Message.builder()
                        .role(Role.USER.getValue())
                        .content(smsg.getUserMsg())
                        .build());
            }
            if (smsg.getBackMsg() != null) {
                msgs.add(Message.builder()
                        .role(Role.ASSISTANT.getValue())
                        .content(smsg.getBackMsg())
                        .build());
            }
        }

        // Current user message
        msgs.add(Message.builder()
                .role(Role.USER.getValue())
                .content(msg.getMsg())
                .build());

        return msgs;
    }

    private void handleGenerationResult(
            GenerationResult message,
            Farm2LlmMessageHandleInter handle,
            AtomicBoolean inThinking,
            StringBuilder allReasoningText,
            StringBuilder allContentText) {

        try {
            var output = message.getOutput();
            if (output.getChoices() != null && !output.getChoices().isEmpty()) {
                Message msg = output.getChoices().get(0).getMessage();
                String reasoning = msg.getReasoningContent();
                String content = msg.getContent();

                // 处理 reasoning 增量
                if (reasoning != null) {
                    String newReasoning = getNewPart(reasoning, allReasoningText);
                    if (!newReasoning.isEmpty()) {
                        if (!inThinking.get()) {
                            handle.onMsg("<think>");
                            inThinking.set(true);
                        }
                        allReasoningText.append(newReasoning);
                        handle.onMsg(newReasoning);
                    }
                }

                // 处理 content 增量
                if (content != null) {
                    String newContent = getNewPart(content, allContentText);
                    if (!newContent.isEmpty()) {
                        if (inThinking.get()) {
                            handle.onMsg("</think>");
                            inThinking.set(false);
                        }
                        allContentText.append(newContent);
                        handle.onMsg(newContent);
                    }
                }

            } else {
                // fallback: some models return text directly
                String text = output.getText();
                if (text != null) {
                    String newText = getNewPart(text, allContentText);
                    if (!newText.isEmpty()) {
                        allContentText.append(newText);
                        handle.onMsg(newText);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("处理模型输出片段时发生异常", e);
            // 不中断流，继续处理后续 chunk
        }
    }

    private String getNewPart(String current, StringBuilder accumulated) {
        if (current == null || current.isEmpty()) {
            return "";
        }
        int len = accumulated.length();
        if (len > current.length()) {
            // 服务端重置内容（如中断后重试）
            accumulated.setLength(0);
            return current;
        }
        String accStr = accumulated.toString();
        if (current.startsWith(accStr)) {
            return current.substring(len);
        } else {
            // 内容不一致，可能新会话或错误，重置缓存
            accumulated.setLength(0);
            return current;
        }
    }
}