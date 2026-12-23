package org.farm2.flow.enums;

/**
 * 流程实例状态（内部常量；M4.2 运行时启用，本批仅随建表预留）
 *
 * @author SPL
 */
public class FlowInstanceState {
    /** 运行中 */
    public static final String RUNNING = "1";
    /** 完成（含"拒绝"路径——拒绝=办理按钮返回值条件路由到结束节点，实例仍正常完成；驳回语义已废弃） */
    public static final String COMPLETE = "2";
    /** 取消（管理员终止） */
    public static final String CANCELED = "4";
    /** 异常 */
    public static final String ERROR = "5";
}
