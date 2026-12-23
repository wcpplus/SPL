package com.farm2.llm.client.impl;

import com.alibaba.dashscope.aigc.multimodalconversation.MultiModalConversation;
import com.alibaba.dashscope.aigc.multimodalconversation.MultiModalConversationMessage;
import com.alibaba.dashscope.aigc.multimodalconversation.MultiModalConversationOutput;
import com.alibaba.dashscope.aigc.multimodalconversation.MultiModalConversationParam;
import com.alibaba.dashscope.aigc.multimodalconversation.MultiModalConversationResult;
import com.alibaba.dashscope.aigc.multimodalconversation.MultiModalMessageItemText;
import com.alibaba.dashscope.common.MultiModalMessage;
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
import org.farm2.llm.utils.LlmClientImplUtils;
import org.farm2.tools.json.FarmJsons;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 阿里云百炼多模态对话客户端（MultiModalConversation 接口）
 * 老的 Generation 接口不支持 qwen3.8 等新系列模型（会报"url error"），
 * 新系列模型统一走多模态对话端点，本实现用于支持这些模型。
 */
public class Farm2LlmDashscopeMmClientImpl implements Farm2LlmClientInter {

    private static final Logger log = LoggerFactory.getLogger(Farm2LlmDashscopeMmClientImpl.class);

    private LlmClient paras = null;

    static {
        LlmClientImplUtils.registImpl(
                LlmFuncKeyEnum.TALK,
                "阿里云多模态对话",
                "阿里云百炼MultiModalConversation接口，支持qwen3.8等新系列模型（老Generation接口不支持）",
                Farm2LlmDashscopeMmClientImpl.class
        );
    }

    @Override
    public String getName() {
        return "ALIYUN_DASHSCOPE_MM_SDK";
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

        List<MultiModalConversationMessage> msgs = buildMessages(msg);

        if (log.isDebugEnabled()) {
            log.debug("Sending messages to DashScope MultiModal: {}", FarmJsons.toFormatJson(msgs));
        }

        // 用 subscribe + latch 替代 blockingForEach：拿到 Disposable 后可在取消时 dispose 上游，
        // 真正中断到模型的流。语义仍是同步阻塞，与既有调用方兼容。
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> errorRef = new AtomicReference<>();
        // 保证 onClosed 只回调一次：取消路径与正常完成路径都可能触发
        AtomicBoolean closed = new AtomicBoolean(false);
        AtomicBoolean inThinking = new AtomicBoolean(false);

        try {
            MultiModalConversation conversation = new MultiModalConversation();
            MultiModalConversationParam.MultiModalConversationParamBuilder<?, ?> builder = MultiModalConversationParam.builder()
                    .apiKey(paras.getApikey())
                    .model(paras.getModelkey())
                    .messages(new ArrayList<>(msgs));
            if (paras.getThinkable() != null && paras.getThinkable().equals("0")) {
                builder.enableThinking(false);
            }
            MultiModalConversationParam param = builder.build();
            Flowable<MultiModalConversationResult> result = conversation.streamCall(param);

            Disposable disposable = result.subscribe(
                    message -> {
                        // 每个 chunk 到达时检查取消：已取消则放弃后续处理
                        if (ct.isCancelled()) {
                            return;
                        }
                        handleConversationResult(message, handle, inThinking);
                    },
                    throwable -> {
                        errorRef.set(throwable);
                        done.countDown();
                    },
                    done::countDown
            );

            // 用户点停止：dispose 上游流并释放等待线程
            ct.onCancel(() -> {
                disposable.dispose();
                done.countDown();
            });

            done.await();

            // 取消优先于错误：即使 dispose 引发了底层 IO 异常，也按“正常停止”处理
            if (ct.isCancelled()) {
                closeQuietly(handle, closed);
                throw new CancelledException("模型生成已被取消");
            }
            if (errorRef.get() != null) {
                Throwable e = errorRef.get();
                log.error("调用 DashScope 多模态模型失败", e);
                handle.onError(e, e.getMessage());
                throw new RuntimeException("DashScope 调用异常: " + e.getMessage(), e);
            }

            // 流正常结束时若还在思考中，关闭思考标签
            if (inThinking.get()) {
                handle.onMsg("</think>");
                inThinking.set(false);
            }
            closeQuietly(handle, closed);
            return new LlmSendInfo(FarmJsons.toFormatJson(msgs).length());

        } catch (CancelledException e) {
            throw e;
        } catch (Exception e) {
            log.error("调用 DashScope 多模态模型失败", e);
            handle.onError(e, e.getMessage());
            throw new RuntimeException("DashScope 调用异常: " + e.getMessage(), e);
        }
    }

    /**
     * 取消/正常结束时的统一收尾：幂等地回调一次 {@link Farm2LlmMessageHandleInter#onClosed()}。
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

    private List<MultiModalConversationMessage> buildMessages(AiTextPrompt msg) {
        List<MultiModalConversationMessage> msgs = new ArrayList<>();
        // System message
        if (msg.getSysTip() != null && !msg.getSysTip().trim().isEmpty()) {
            msgs.add(buildTextMessage(Role.SYSTEM.getValue(), msg.getSysTip()));
        }

        // History
        for (AiMsgDto smsg : msg.getHisMsgs()) {
            if (smsg.getUserMsg() != null) {
                msgs.add(buildTextMessage(Role.USER.getValue(), smsg.getUserMsg()));
            }
            if (smsg.getBackMsg() != null) {
                msgs.add(buildTextMessage(Role.ASSISTANT.getValue(), smsg.getBackMsg()));
            }
        }

        // Current user message
        msgs.add(buildTextMessage(Role.USER.getValue(), msg.getMsg()));

        return msgs;
    }

    private MultiModalConversationMessage buildTextMessage(String role, String text) {
        return MultiModalConversationMessage.builder()
                .role(role)
                .content(List.of(new MultiModalMessageItemText(text)))
                .build();
    }

    /**
     * 处理流式返回片段。多模态端点的流式默认为增量输出，直接转发增量即可。
     */
    private void handleConversationResult(
            MultiModalConversationResult message,
            Farm2LlmMessageHandleInter handle,
            AtomicBoolean inThinking) {
        try {
            MultiModalConversationOutput output = message.getOutput();
            if (output == null || output.getChoices() == null || output.getChoices().isEmpty()) {
                return;
            }
            MultiModalMessage msg = output.getChoices().get(0).getMessage();
            if (msg == null) {
                return;
            }

            // 处理深度思考增量
            String reasoning = msg.getReasoningContent();
            if (reasoning != null && !reasoning.isEmpty()) {
                if (!inThinking.get()) {
                    handle.onMsg("<think>");
                    inThinking.set(true);
                }
                handle.onMsg(reasoning);
            }

            // 处理正文增量
            String text = extractText(msg.getContent());
            if (!text.isEmpty()) {
                if (inThinking.get()) {
                    handle.onMsg("\n\n</think>");
                    inThinking.set(false);
                }
                handle.onMsg(text);
            }
        } catch (Exception e) {
            log.warn("处理模型输出片段时发生异常", e);
            // 不中断流，继续处理后续 chunk
        }
    }

    /**
     * 从多模态消息内容中提取文本（content 为 [{text:...},...] 结构）
     */
    private String extractText(List<Map<String, Object>> content) {
        if (content == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> item : content) {
            Object text = item.get("text");
            if (text != null) {
                sb.append(text);
            }
        }
        return sb.toString();
    }
}
