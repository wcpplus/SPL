package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 受理总台全过程日志节点（端点 7 receipt-view）。
 * 受理面可见全部动作（含 SAVE_DRAFT/RESTORE 等内部动作，本人时间线仍按白名单过滤）；
 * 处理人只给姓名不给登录名，NONE 哨兵翻译为 null 由前端显「—」。
 *
 * @author farm2-perf
 */
@Data
public class ReceiptLogNode {

    /** 动作码（ACTION 十值） */
    private String action;
    /** 动作中文名 */
    private String actionName;
    /** 发生时间 yyyyMMddHHmmss */
    private String ctime;
    /** 操作人姓名（系统动作为系统） */
    private String operatorName;
    /** 动作前处理人姓名（无则 null） */
    private String fromName;
    /** 动作后处理人姓名（无则 null） */
    private String toName;
    /** 退回/作废/撤回原因 */
    private String reason;
    /** 处理意见或白话摘要 */
    private String content;
}
