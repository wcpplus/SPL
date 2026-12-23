package org.farm2.llm.domainx;

import lombok.Data;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.llm.config.AiConfig;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.material.AiMaterial;

import java.util.List;

/**
 * 封装用户AI问题
 */
@Data
public class AiMsg {
    private String id;
    private String userMsg;//用户问题
    private String backMsg;//系统返回消息
    private List<String> historyIds;
    private List<AiMaterial> materials;//引用材料
    private AiConfig config;//配置
    private LlmCommandModelEnum commandMode;// 指令模式:智能检索\创作助手\表单完善登录
    private FarmUserContext userContext;
}
