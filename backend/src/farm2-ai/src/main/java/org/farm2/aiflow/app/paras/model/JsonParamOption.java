package org.farm2.aiflow.app.paras.model;

import lombok.Data;

@Data
public class JsonParamOption {
    private String label;
    private String value;
    /**
     * 可选的详细说明（纯界面展示，如 Agent 工具复选项的完整能力描述——
     * 前端在选项行尾以 ⓘ 弹层展示；不下发给任何模型）。null=不显示 ⓘ。
     */
    private String note;

    public JsonParamOption(String label, String value) {
        this.label = label +":"+ value;
        this.value = value;
    }

    public JsonParamOption() {
    }
}
