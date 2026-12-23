package org.farm2.skc.enums;

/**
 * 知识状态
 */

public enum KnowStateEnum {
    //1开放、
    ABLE("1"),
    // 0禁用、
    DISABLE("0"),
    // 2待审核、
    WAIT_AUDIT("2"),
    // 3归档、
    BACKUP("3"),
    // 9删除
    DEL("9"),
    ;
    private String key;

    KnowStateEnum(String key) {
        this.key = key;
    }

    public String getKey() {
        return key;
    }
}
