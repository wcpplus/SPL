package org.farm2.service.impl;

import org.farm2.aiflow.app.model.AiAppRunResult;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.aiflow.service.AiflowAppServiceInter;
import org.farm2.aiflow.service.AiDirectChatServiceInter;
import org.farm2.aiflow.service.FarmAiAppRunnerInter;
import org.farm2.flow.face.AiAppRunFace;
import org.farm2.flow.face.AiNodeResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 工作流 AI 节点 SPI 的 service 实现（M4.4）：
 * APP 形态转调 farm2-ai 智能应用同步入口；CHAT 形态转调直调模型服务；
 * AI 模块的结果结构在此转换为 flow 侧 {@link AiNodeResult}。
 *
 * @author SPL
 */
@Service
public class AiAppRunFaceImpl implements AiAppRunFace {

    @Autowired
    private FarmAiAppRunnerInter farmAiAppRunner;
    @Autowired
    private AiDirectChatServiceInter aiDirectChatService;
    @Autowired
    private AiflowAppServiceInter aiflowAppService;

    @Override
    public AiNodeResult runApp(String appKey, Map<String, String> slotInputs, long timeoutSeconds) {
        return toNodeResult(farmAiAppRunner.runSync(appKey, slotInputs, timeoutSeconds));
    }

    @Override
    public AiNodeResult runChat(String llmClientId, String sysPrompt, String userPrompt, long timeoutSeconds) {
        return toNodeResult(aiDirectChatService.chat(llmClientId, sysPrompt, userPrompt, timeoutSeconds));
    }

    @Override
    public boolean appExists(String appKey) {
        if (appKey == null || appKey.isBlank()) {
            return false;
        }
        AiflowApp app = aiflowAppService.getAppByKey(appKey.trim());
        return app != null;
    }

    private AiNodeResult toNodeResult(AiAppRunResult result) {
        if (result == null) {
            return new AiNodeResult();
        }
        return new AiNodeResult(result.getText(), result.getModelInput(),
                result.getModelOutput(), result.getCostMs());
    }
}
