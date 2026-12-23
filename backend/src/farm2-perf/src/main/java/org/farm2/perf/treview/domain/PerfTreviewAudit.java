package org.farm2.perf.treview.domain;

import lombok.Data;

/**
 * 盘点独立留痕（perf_treview_audit，P6-1）：只追加表，精简骨架（无 ETIME/EUSERKEY/STATE/NOTE）。
 * 项目级动作（定稿/重算/作废）MEMBERKEY='NONE'；从格/到格用 BEFOREVAL/AFTERVAL 同构承载。
 *
 * @author farm2-perf
 */
@Data
public class PerfTreviewAudit {
    private String id;
    private String ctime;
    /** 骨架审计人（与 OPERKEY 同为操作人登录名） */
    private String cuserkey;
    private String treviewid;
    /** 人员 KEY；项目级动作为 NONE */
    private String memberkey;
    /** 操作人登录名 */
    private String operkey;
    /** 操作人姓名冗余 */
    private String opername;
    /** 动作：MOVE/PLACE/RESTORE/RECALC/TAG/REMOVE/FINALIZE/REOPEN/VOID/MEMBER_REVISE */
    private String action;
    /** 从格/原值（坐标 binX,binY 或标签 key） */
    private String beforeval;
    /** 到格/新值 */
    private String afterval;
    /** 调整理由（选填） */
    private String reason;
}
