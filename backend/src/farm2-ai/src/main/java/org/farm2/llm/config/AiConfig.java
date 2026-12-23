package org.farm2.llm.config;

import lombok.Data;

/**
 * 行为配置
 */

public class AiConfig {
    /**
     * 是否从知识库检索资料
     */
    private Boolean kmUsed;

    /**
     * 知识库检索类型
     */
    private String kmModel;//    all:全库，searchView:检索视图，customize：自定义

    /**
     * 知识检索条件
     */
    private String kmParas;//    none,searchViewId,json

    public String getKmModel() {
        return kmModel;
    }

    public String getKmParas() {
        return kmParas;
    }

    public void setKmModel(String kmModel) {
        this.kmModel = kmModel;
    }

    public void setKmParas(String kmParas) {
        this.kmParas = kmParas;
    }

    public boolean isKmUsed() {
        if (kmUsed == null) {
            kmUsed = false;
        }
        return kmUsed;
    }

    public Object getKmUsed() {
        return kmUsed;
    }

    public void setKmUsed(boolean kmUsed) {
        this.kmUsed = kmUsed;
    }
}
