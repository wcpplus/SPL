package org.farm2.flow.enums;

/**
 * 流程节点类型（内部常量；6 类节点各一个后端实现类，SPI 注册表 M4.2 落地）
 *
 * @author SPL
 */
public class FlowNodeType {
    /** 启动节点（绑表单，恰 1 个） */
    public static final String START = "START";
    /** 人工表单节点（审批/录入） */
    public static final String USER_FORM = "USER_FORM";
    /** AI 节点（APP 智能应用 / CHAT 简单问答 双形态） */
    public static final String AI_NODE = "AI_NODE";
    /** 业务动作节点 */
    public static final String BIZ_ACTION = "BIZ_ACTION";
    /** 事件触发节点（自动节点：按配置发布事件，无待办/无失败分支） */
    public static final String EVENT_TRIGGER = "EVENT_TRIGGER";
    /** 变量工具节点（零配置=纯流转/接线柱；配置规则=复制变量/模板生成/常量赋值） */
    public static final String VAR_SET = "VAR_SET";
    /** 定时等待节点 */
    public static final String TIMER = "TIMER";
    /** 结束节点（≥1 个） */
    public static final String END = "END";
}
