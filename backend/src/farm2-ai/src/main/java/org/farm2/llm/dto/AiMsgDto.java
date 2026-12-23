package org.farm2.llm.dto;

import lombok.Data;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.llm.config.AiConfig;
import org.farm2.llm.enums.AiMaterialModel;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.material.AiMaterial;

import java.util.ArrayList;
import java.util.List;

/**
 * 封装用户AI问题(从前台传递过来)
 */
@Data
public class AiMsgDto {
    private String id;
    private String userMsg;//用户问题
    private String backMsg;//系统返回消息
    private List<String> historyIds;
    private List<AiMaterial> materials;//引用材料
    private AiConfig config;//配置
    private String commandMode;// 指令模式:智能检索\创作助手\表单完善登录
    private String aiFlowAppKey;//智能应用KEY，通过该key进入流程
    private FarmUserContext userContext;
    private String logLevel;
    //--------------------------------------------------------------------
    private List<AiMsgDto> historyMsgs;//历史消息

    //--------------------------------------------------------------------
    public AiMsgDto() {
    }

    public AiMsgDto(String userMsg, String model) {
        this.userMsg = userMsg;
        this.commandMode = model;
    }

    /**
     * 构造历史消息时使用
     *
     * @param id
     * @param userMsg
     * @param backMsg
     */
    public AiMsgDto(String id, String userMsg, String backMsg) {
        this.id = id;
        this.userMsg = userMsg;
        this.backMsg = backMsg;
    }

    public AiMsgDto addMaterial(AiMaterialModel model, String text, String id) {
        initMaterials();
        AiMaterial material = new AiMaterial();
        material.setModel(model);
        material.setText(text);
        if (StringUtils.isNotBlank(id)) {
            material.setId(id);
        }
        materials.add(material);
        return this;
    }

    public AiMsgDto addMaterial(AiMaterialModel model, String text) {
        return addMaterial(model, text, null);
    }

    public void initMaterials() {
        if (materials == null) {
            materials = new ArrayList<>();
        }
    }

    /**
     * 是否存在有url引用的材料
     *
     * @return
     */
    public boolean hasMaterialsWithUrl() {
        return materials.stream().filter(node -> StringUtils.isNotBlank(node.getUrl())).toList().size() > 0;
    }

    public AiConfig getConfig() {
        if (config == null) {
            config = new AiConfig();
        }
        return config;
    }
}
