package org.farm2.social.enums;

import lombok.Getter;

/**
 * 事件消息模板标识枚举（占位符）
 */
public enum SkcEmsgTemplateFlagEnum {
    USER_NAME("USER_NAME", "操作用户名称"),//用户名称
    USER_KEY("USER_KEY", "操作用户key"),// 用户key
    OBJ_NAME("OBJ_NAME", "操作对象名称"),// 操作对象名称
    OBJ_TYPE("OBJ_TYPE", "操作对象类型"),// 操作对象类型
    OBJ_ID("OBJ_ID", "操作对象ID"),// 操作对象ID
    ACTION_NAME("ACTION_NAME", "动作名称"),// 动作名称
    TIME("TIME", "事件发生时间"),// 事件发生时间
    SUBJECT("SUBJECT", "事件主题"),// 事件主题
    CONTENT("CONTENT", "事件描述"),// 事件描述（F2Event.content；可含占位符，注入后随后续轮次展开）
    OBJ_USER_NAME("OBJ_USER_NAME", "对象所属人名称"),// 对象所属人名称
    OBJ_USER_KEY("OBJ_USER_KEY", "对象所属人key"),// 对象所属人key
    ;
    private final String flag;
    @Getter
    private final String note;

    SkcEmsgTemplateFlagEnum(String flag, String note) {
        this.flag = flag;
        this.note = note;
    }

    public String getFlag() {
        return "{" + flag + "}";
    }

    public static SkcEmsgTemplateFlagEnum getByFlag(String flag) {
        for (SkcEmsgTemplateFlagEnum flagEnum : SkcEmsgTemplateFlagEnum.values()) {
            if (flagEnum.getFlag().equals(flag)) {
                return flagEnum;
            }
        }
        return null;
    }


}
