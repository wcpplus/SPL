package org.farm2.skc.enums;


/**
 * 业务模型
 */
public enum FarmPermAppModelEnum {
    TYPE("知识分类授权");
    String title;

    private FarmPermAppModelEnum(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }

}
