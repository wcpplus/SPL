package org.farm2.aiflow.app.component.enums;

/**
 * 用户消息类型
 */
public enum AiAppMsgTypeEnum {
    SYS_BR("换行"),
    USER_MSG("用户消息"),
    SYS_MSG("系统消息");
    private final String name;

    AiAppMsgTypeEnum(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}
