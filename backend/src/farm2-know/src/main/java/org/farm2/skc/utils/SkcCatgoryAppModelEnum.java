package org.farm2.skc.utils;

/**
 * 标签类别业务类型（比如在考试题目中会展示对应的类别标签）
 */
public enum SkcCatgoryAppModelEnum {

    WTS_SUBJECT("题目"), NONE("无");

    private final String title;

    SkcCatgoryAppModelEnum(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
