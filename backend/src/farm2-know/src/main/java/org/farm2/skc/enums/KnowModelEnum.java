package org.farm2.skc.enums;

/**
 * 知识模型
 */
public enum KnowModelEnum {
    DOC_KNOW("1");

    private String key;

    KnowModelEnum(String key) {
        this.key = key;
    }

    public String getKey() {
        return key;
    }
}
