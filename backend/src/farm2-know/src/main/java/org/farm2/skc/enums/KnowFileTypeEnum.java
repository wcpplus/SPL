package org.farm2.skc.enums;

/**
 * 知识和附件的关联类型
 */
public enum KnowFileTypeEnum {

    /**
     * 主文本文档
     */
    MAIN_DOC("1"),
    /**
     * 主文本文档
     */
    KNOW_IMG("3"),
    /**
     * 主文本文档
     */
    KNOW_MEDIA("4"),
    /**
     * 知识附件
     */
    KNOW_FILE("2");

    private String key;

    KnowFileTypeEnum(String key) {
        this.key = key;
    }

    public String getKey() {
        return key;
    }
}
