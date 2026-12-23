package com.farm2.llm.client.impl;

import com.alibaba.dashscope.aigc.generation.Generation;
import com.alibaba.dashscope.aigc.generation.GenerationParam;
import com.alibaba.dashscope.aigc.generation.GenerationResult;
import com.alibaba.dashscope.common.Message;
import com.alibaba.dashscope.common.Role;
import com.farm2.llm.client.CancellationToken;
import com.farm2.llm.client.exceptions.CancelledException;
import com.farm2.llm.client.handle.inter.Farm2LlmMessageHandleInter;
import com.farm2.llm.client.impl.deepseek.DeepSeekClient;
import com.farm2.llm.client.impl.deepseek.DeepSeekMsgHandler;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import io.reactivex.Flowable;
import org.apache.commons.lang3.StringUtils;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.domainx.LlmSendInfo;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.utils.LLmMsgPrinter;
import org.farm2.llm.utils.LlmClientImplUtils;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.json.FarmJsons;

import java.time.Duration;
import java.util.*;

public class Farm2LlmDeepseekClientImpl implements Farm2LlmClientInter {
    private LlmClient paras = null;

    static {
        //注册大模型客户端
        LlmClientImplUtils.registImpl(LlmFuncKeyEnum.TALK, "深度求索DS模型", "自定义客户端", Farm2LlmDeepseekClientImpl.class);
    }

    @Override
    public String getName() {
        return "SDQS_DEEPSEEK_SDK";
    }

    @Override
    public Map<String, ParamConf> getNeedParams() {
        return Map.of(
                "baseurl", ParamConf.of("https://api.deepseek.com/v1/chat/completions", true),
                "apikey", ParamConf.optional(),
                "modelkey", ParamConf.required(),
                "tokensize", ParamConf.of("10000", true),
                "toolable", ParamConf.of("1", false)
        );
    }

    /**
     * 共享的 DeepSeekClient（内部持有 OkHttpClient 连接池，构建成本高且构建后不可变、线程安全，
     * init 时构建一次复用，禁止每次 sendMsg 新建）
     */
    private volatile DeepSeekClient deepSeekClient;

    @Override
    public void init(LlmClient client) {
        paras = client;
        this.deepSeekClient = new DeepSeekClient.Builder(client.getApikey())
                .connectTimeout(Duration.ofSeconds(10))
                .baseUrl(client.getBaseurl())// "https://api.deepseek.com/v1/chat/completions"
                .readTimeout(Duration.ofSeconds(30))
                .model(client.getModelkey())
                .build();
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
        List<Map<String, String>> msgs = new ArrayList<>();
        try {
            // 构建历史消息
            msgs.add(DeepSeekClient.system(msg.getSysTip()));
            for (AiMsgDto smsg : msg.getHisMsgs()) {
                msgs.add(DeepSeekClient.user(smsg.getUserMsg()));
                msgs.add(DeepSeekClient.assistant(FarmStringUtils.deleteThinkTag(smsg.getBackMsg())));
            }
            // 构建用户消息
            msgs.add(DeepSeekClient.user(msg.getMsg()));
            LLmMsgPrinter.println(FarmJsons.toFormatJson(msgs));
            DeepSeekClient client = this.deepSeekClient;
            final Boolean[] isReasoning = {null};
            client.chatSync(msgs, new DeepSeekMsgHandler() {
                @Override
                public void onReasoningContent(String s) {
                    if (isReasoning[0] == null) {
                        isReasoning[0] = true;
                        handle.onMsg("<think>");
                    } else {
                        if (isReasoning[0]) {
                            //不做处理
                        } else {
                            isReasoning[0] = true;
                            handle.onMsg("<think>");
                        }
                    }
                    handle.onMsg(s);
                }

                @Override
                public void onContent(String s) {
                    if (isReasoning[0] == null) {
                        isReasoning[0] = false;
                    } else {
                        if (isReasoning[0]) {
                            //不做处理
                            handle.onMsg("</think>");
                            isReasoning[0] = false;
                        } else {
                            //不是思考，不处理
                        }
                    }
                    handle.onMsg(s);
                }

                @Override
                public void onComplete(String r, String c) {
                    // 正常结束与取消都回调 onClosed：取消是正常终止，直接持有 SseEmitter 的调用方
                    // （如 /api/llmtest/stream）需要靠它 complete 关闭连接；AiSyncUtils 路径会再自行
                    // 检查 token 抛 CancelledException，不受影响。
                    handle.onClosed();
                }

                @Override
                public void onError(Throwable error) {
                    handle.onError(error, error.getMessage());
                }
            }, ct);
            // chatSync 因取消而返回（Call.cancel 触发 onComplete 收尾、latch 释放）：
            // 直接抛 CancelledException，让上层（AiSyncUtils / 节点）按“正常停止”处理
            if (ct.isCancelled()) {
                throw new CancelledException("模型生成已被取消");
            }
        } catch (CancelledException e) {
            throw e;
        } catch (Exception e) {
            handle.onError(e, e.getMessage());
        }
        return new LlmSendInfo(FarmJsons.toFormatJson(msgs).length());
    }


}
