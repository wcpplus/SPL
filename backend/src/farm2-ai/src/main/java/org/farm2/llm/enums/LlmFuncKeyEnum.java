package org.farm2.llm.enums;

/**
 * 功能类型
 */
public enum LlmFuncKeyEnum {
    TALK("对话模型客户端"), EMB("向量模型客户端"), IMG_U("图像理解模型客户端");

    private String title;

    LlmFuncKeyEnum(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
