package org.farm2.skc.enums;


/**
 * 授权对象类型
 */
public enum FarmPermObjModelEnum {
    ROLE("角色"),AUDIT_FLOW("审核流程");
    String title;

    private FarmPermObjModelEnum(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
