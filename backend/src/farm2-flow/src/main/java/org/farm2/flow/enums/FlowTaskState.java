package org.farm2.flow.enums;

/**
 * 人工任务状态与决策常量（M4.2 运行时）
 *
 * @author SPL
 */
public class FlowTaskState {
    /** 待办 */
    public static final String TODO = "1";
    /** 已完成（正常办理或转交；具体语义看 DECISION） */
    public static final String DONE = "2";
    /** 已作废（or-sign：同节点任一候选人完成后其余任务作废） */
    public static final String VOID = "9";

    /** DECISION：转交（原任务保留已办轨迹） */
    public static final String DECISION_TRANSFER = "TRANSFER";
    /** DECISION：作废占位（STATE=9 的行写入） */
    public static final String DECISION_VOID = "VOID";
}
