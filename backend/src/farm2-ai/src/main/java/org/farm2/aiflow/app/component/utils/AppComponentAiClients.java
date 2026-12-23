package org.farm2.aiflow.app.component.utils;

import com.farm2.llm.client.inter.Farm2LlmClientInter;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.base.web.Farm2BeanFactory;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.llm.service.impl.LlmClientServiceImpl;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;

import java.util.List;

public class AppComponentAiClients {

    public static Farm2LlmClientInter getTalkClient(String llmClientId, AiAppRunnerContext context) {
        try {
            LlmClientServiceInter llmClientService = (LlmClientServiceInter) Farm2BeanFactory.getBean(LlmClientServiceImpl.class);
            if ("AUTO".equals(llmClientId)) {
                LlmClient client = llmClientService.getAutoClient(LlmFuncKeyEnum.TALK, true);
                if (client == null) {
                    return null;
                }
                llmClientId = client.getId();
                context.log(client.getModelkey(), "为当前模型", AiAppLogEnums.Info);
            } else {
                LlmClient client = llmClientService.getLlmClientById(llmClientId);
                context.log(client.getModelkey(), "为当前模型", AiAppLogEnums.Info);
            }
            return llmClientService.getTalkClientById(llmClientId);
        } catch (Exception e) {
            throw new RuntimeException("模型客户端获取异常" + llmClientId + e.getMessage());
        }
    }

    public static String getEmbClientId(String llmClientId) {
        try {
            LlmClientServiceInter llmClientService = (LlmClientServiceInter) Farm2BeanFactory.getBean(LlmClientServiceImpl.class);
            if ("AUTO".equals(llmClientId)) {
                LlmClient client = llmClientService.getAutoClient(LlmFuncKeyEnum.EMB, true);
                if (client == null) {
                    return null;
                }
                llmClientId = client.getId();
            }
            return llmClientId;
        } catch (Exception e) {
            throw new RuntimeException("模型客户端获取异常" + llmClientId + e.getMessage());
        }
    }
}
