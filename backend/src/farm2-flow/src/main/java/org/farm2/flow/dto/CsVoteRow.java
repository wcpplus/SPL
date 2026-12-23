package org.farm2.flow.dto;

import lombok.Data;

/**
 * 会签投票行（办理窗进度/实例详情用，v0.11.0）。
 *
 * @author SPL
 */
@Data
public class CsVoteRow {
    /** 办理人登录名 */
    private String assigneekey;
    /** 办理人姓名（解析失败退登录名） */
    private String assigneename;
    /** 任务状态：1待办、2已离开、9作废 */
    private String state;
    /** 决策：按钮 value / TRANSFER / VOID */
    private String decision;
    /** 作废原因码（SHORT_CIRCUIT/STOP） */
    private String note;
    /** 完成时间 */
    private String donetime;
}
