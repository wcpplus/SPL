package org.farm2.perf.domain;

import lombok.Data;

/**
 * 申诉处理日志（P5-R3，对应表 perf_appeal_log，详设 §9.4/§20.2）。
 * 只追加，不物理改历史；ACTION 十值见 PerfAppealConstants.LOG_*。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealLog {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态（日志只追加，恒 1） */
    private String state;
    private String note;
    /** 申诉单 ID */
    private String appealid;
    /** CREATE/ASSIGN/REASSIGN/SAVE_DRAFT/RESTORE/RETURN/FINISH/CANCEL/WITHDRAW/VOID */
    private String action;
    /** 动作前处理人 loginname */
    private String fromkey;
    /** 动作后处理人 loginname */
    private String tokey;
    /** 退回/作废/撤回等原因（512 字） */
    private String reason;
    /** 处理意见或白话摘要（匿名脱敏口径） */
    private String content;
    /** 退回草稿、恢复来源等结构化内容；大草稿只存快照定位，内容进 perf_rsnapshot_chunk */
    private String detailjson;
}
