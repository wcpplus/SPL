package org.farm2.flow.engine;

/**
 * 人工节点指派人规则（节点 PARAS.assigneeRule；口径与前端 flowTypes.ts 一致）。
 *
 * @author SPL
 */
public enum FlowAssigneeRule {
    /** 指定用户：assigneeKeys=登录名 */
    USER,
    /** 指定角色：assigneeKeys=角色 KEYID，取角色全部成员 */
    ROLE,
    /** 指定岗位：assigneeKeys=hr_position.ID，取岗位全部当前在任者（主岗/兼岗均算） */
    POSITION,
    /** 发起人的直属上级（HR 汇报线） */
    MANAGER,
    /** 发起人本人 */
    STARTER,
    /** 上级机构某职务在任者（PARAS.dutyid） */
    DUTY_UPORG;

    /** 容错解析：未知/空白规则按 MANAGER（PARAS 默认值） */
    public static FlowAssigneeRule parse(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return MANAGER;
        }
        try {
            return valueOf(raw.trim());
        } catch (IllegalArgumentException e) {
            return MANAGER;
        }
    }
}
