package org.farm2.social.enums;

/**
 * 站内消息接收者类型枚举
 *
 * @author wangyong
 */
public enum SkcEmsgReceiverTypeEnum {
    ACTION_USER("事件触发者"),           // 执行操作的用户
    OBJECT_USER("事件对象作者"),            // 被操作对象的创建者/所有者
    SPECIFIED_USER("指定用户"),          // RECEIVER_KEY = 用户key
    SPECIFIED_ROLE("指定角色"),              // RECEIVER_KEY = 角色key
    SPECIFIED_POSITION("指定岗位"),          // RECEIVER_KEY = HR岗位ID，通知当前在岗人员（随任职台账自动流转）
    ACTION_USER_MANAGER("触发者的直接领导"),      // 触发者当前有效汇报关系的上级；无汇报关系/落空(NONE)静默跳过
    OBJECT_USER_MANAGER("对象作者的直接领导"),    // 对象作者当前有效汇报关系的上级；同上静默跳过
    EVENT_RECEIVERS("事件携带接收人群"),      // 业务发射事件时一次性携带的名单（F2Event.receiverKeys）；RECEIVERKEY 留空，事件未带名单时解析为 0 人静默跳过
    // ALL_USERS("所有用户")
    ;
    private final String note;

    SkcEmsgReceiverTypeEnum(String note) {
        this.note = note;
    }

    public String getNote() {
        return note;
    }

    public static SkcEmsgReceiverTypeEnum getByCode(String code) {
        for (SkcEmsgReceiverTypeEnum value : SkcEmsgReceiverTypeEnum.values()) {
            if (value.name().equals(code)) {
                return value;
            }
        }
        return null;
    }
}
