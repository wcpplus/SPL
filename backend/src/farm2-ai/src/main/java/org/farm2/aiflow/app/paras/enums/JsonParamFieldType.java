package org.farm2.aiflow.app.paras.enums;


public enum JsonParamFieldType {
    TEXT("文本"),       // 单行文本
    NUMBER("数字"),       // 数字
    TEXTAREA("多行文本"),    // 多行文本
    SELECT("下拉"),      // 下拉选择
    RADIO("单选"),       // 单选框
    CHECKBOX("复选框"),  // 复选框
    SWITCH("开关"),    // 开关 (Boolean)
    DATE("日期"),     // 日期选择
    PASSWORD("密码"),   // 密码框
    CHAT_MODEL_LLM("LLM对话模型"),
    EMBEDDING_MODEL_LLM("向量嵌入模型"),
    SELECT_MANY_DOC_MODEL("内容模型多选"),
    KNOW_TYPES("知识分类多选"),
    KNOW_TAGS("知识标签多选"),
    ;
    private String title;

    JsonParamFieldType(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
