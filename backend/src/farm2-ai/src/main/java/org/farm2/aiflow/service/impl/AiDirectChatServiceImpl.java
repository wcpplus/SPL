package org.farm2.aiflow.service.impl;

import com.farm2.llm.client.CancellationToken;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.component.utils.AppComponentUtils;
import org.farm2.aiflow.app.model.AiAppRunResult;
import org.farm2.aiflow.service.AiDirectChatServiceInter;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.llm.utils.AiSyncUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class AiDirectChatServiceImpl implements AiDirectChatServiceInter {

    @Autowired
    private LlmClientServiceInter llmClientService;

    @Override
    public AiAppRunResult chat(String llmClientId, String sysPrompt, String userPrompt, long timeoutSeconds) {
        if (StringUtils.isBlank(llmClientId)) {
            throw new IllegalArgumentException("模型客户端 ID 不能为空");
        }
        if (StringUtils.isBlank(userPrompt)) {
            throw new IllegalArgumentException("用户提示词不能为空");
        }
        if (timeoutSeconds <= 0) {
            throw new IllegalArgumentException("timeoutSeconds 必须为正数");
        }
        String sys = sysPrompt == null ? "" : sysPrompt;
        LlmClient client;
        if ("AUTO".equals(llmClientId)) {
            client = llmClientService.getAutoClient(LlmFuncKeyEnum.TALK, true);
            if (client == null) {
                throw new IllegalStateException("未配置可用的默认对话模型客户端");
            }
        } else {
            client = llmClientService.getLlmClientById(llmClientId);
            if (client == null) {
                throw new IllegalArgumentException("未找到 ID 为 [" + llmClientId + "] 的模型客户端");
            }
        }
        Farm2LlmClientInter talkClient = llmClientService.getTalkClientById(client.getId());
        long startTime = System.currentTimeMillis();
        //不挂流式回调（同步收集完整文本）；不可取消——整体超时由 sendMsgSync 的 timeout 控制
        String backMsg = AiSyncUtils.sendMsgSync(talkClient,
                new AiTextPrompt(userPrompt, sys, LlmCommandModelEnum.NONE),
                timeoutSeconds, msg -> {
                }, CancellationToken.NONE);
        long costMs = System.currentTimeMillis() - startTime;
        return new AiAppRunResult(backMsg,
                AppComponentUtils.buildModelInput(sys, userPrompt), backMsg, costMs);
    }
}
