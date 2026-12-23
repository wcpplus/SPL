package com.farm2.llm.client.impl;

import com.farm2.llm.client.CancellationToken;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.handle.inter.Farm2LlmMessageHandleInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import com.plexpt.chatgpt.ChatGPTStream;
import com.plexpt.chatgpt.entity.chat.ChatCompletion;
import com.plexpt.chatgpt.entity.chat.Message;
import com.plexpt.chatgpt.listener.AbstractStreamListener;
import okhttp3.Response;
import okhttp3.sse.EventSource;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.domainx.LlmSendInfo;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.utils.LLmMsgPrinter;
import org.farm2.llm.utils.LlmClientImplUtils;
import org.farm2.tools.json.FarmJsons;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public class Farm2LlmPlexPtClientImpl implements Farm2LlmClientInter {
    private LlmClient paras = null;

    static {
        //注册大模型客户端
        LlmClientImplUtils.registImpl(LlmFuncKeyEnum.TALK, "通用对话模型", "已测试通过支持阿里云和ollama对话模型", Farm2LlmPlexPtClientImpl.class);
    }
    @Override
    public String getName() {
        return "PlexPt_ChatGPT_SDK";
    }

    @Override
    public Map<String, ParamConf> getNeedParams() {
        return Map.of(
                "baseurl", ParamConf.of("https://api.openai.com", true),
                "apikey", ParamConf.optional(),
                "modelkey", ParamConf.required(),
                "tokensize", ParamConf.of("10000", true),
                "toolable", ParamConf.of("1", false)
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
        ChatGPTStream chatGPTStream = ChatGPTStream.builder()
                .timeout(10000)
                .apiKey(paras.getApikey())
                .apiHost(paras.getBaseurl())
                .build()
                .init();

        List<Message> msgs = new ArrayList<>();
        //这部分内容通常包含对AI行为的重要指示或规则，比如AI应该如何响应用户的问题、应该遵循的伦理标准、需要避免的主题等。它不是直接与用户交互的部分，而是为AI的行为设定框架和界限。
        msgs.add(Message.ofSystem(msg.getSysTip()));
        for (AiMsgDto smsg : msg.getHisMsgs()) {
            msgs.add(Message.of(smsg.getUserMsg()));
            msgs.add(Message.ofAssistant(smsg.getBackMsg()));
        }
        msgs.add(Message.of(msg.getMsg()));
        if (!msg.getCommandModel().equals(LlmCommandModelEnum.CLIENT_TEST)) {
        LLmMsgPrinter.println(FarmJsons.toFormatJson(msgs));
        }
        // 持有 EventSource 引用，供取消时主动关闭（OkHttp SSE 没有别的取消句柄）
        AtomicReference<EventSource> sourceRef = new AtomicReference<>();
        AtomicBoolean closed = new AtomicBoolean(false);
        chatGPTStream.streamChatCompletion(ChatCompletion.builder().model(paras.getModelkey())
                .messages(msgs)
                .build(), new AbstractStreamListener() {
            @Override
            public void onOpen(EventSource eventSource, Response response) {
                sourceRef.set(eventSource);
                // 处理“请求发出前 token 已取消”的竞态
                if (ct.isCancelled()) {
                    eventSource.cancel();
                }
            }

            @Override
            public void onMsg(String s) {
                handle.onMsg(s);
            }

            @Override
            public void onClosed(EventSource eventSource) {
                if (closed.compareAndSet(false, true)) {
                    handle.onClosed();
                }
                eventSource.cancel();
            }

            @Override
            public void onError(Throwable throwable, String s) {
                // 主动取消会让 OkHttp 回调 onFailure（"Canceled"）：属正常停止，回调 onClosed 收尾而非 onError，
                // 否则直接持有 SseEmitter 的调用方（如 /api/llmtest/stream）没人 complete emitter，连接会挂到超时。
                if (ct.isCancelled()) {
                    if (closed.compareAndSet(false, true)) {
                        handle.onClosed();
                    }
                    return;
                }
                handle.onError(throwable, s);
            }
        });

        // 用户点停止：关闭 SSE 连接，停止服务端生成
        ct.onCancel(() -> {
            EventSource es = sourceRef.get();
            if (es != null) {
                es.cancel();
            }
        });
        return new LlmSendInfo(FarmJsons.toFormatJson(msgs).length());
    }
}
