package org.farm2.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 动态计算系统参数，需要计算的参数（不是读取的参数）
 */
@Component
@Slf4j
public class FarmComputeParameterService {
    @Autowired
    private LlmClientServiceInter llmClientServiceImpl;

    /**
     * 当前用户是否有可用AI对话模型
     *
     * @return
     */
    public Boolean getAiAble() {
        //计算当前用户是否有语言模型
        boolean albe = llmClientServiceImpl.getAutoClient(LlmFuncKeyEnum.TALK, true) != null;
        boolean notLoginAiAble = FarmParameter.getInstance().getBooleanParameter("farm2.config.system.ai.offline.able");
        return (FarmUserContextLoader.isLogin() || notLoginAiAble) && albe;
    }
}
