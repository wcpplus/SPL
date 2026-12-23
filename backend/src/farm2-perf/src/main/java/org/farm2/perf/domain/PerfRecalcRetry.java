package org.farm2.perf.domain;

import lombok.Data;

/**
 * 重算失败自动重试队列（F5，对应表 perf_recalc_retry）。
 *
 * <p>运维操作态而非合规账：同考核表同时只许一条活跃行（uk(SHEETID,ACTIVEGUARD)，
 * 活跃行 ACTIVEGUARD=SHEETID；待人工置 NULL 释放 uk，允许多个 NULL 共存）。
 * 失败历史的永久轨走 perf_audit 的 RECALC_FAIL，本表行在重算成功/周期强停/删除时物理清除。
 *
 * @author farm2-perf
 */
@Data
public class PerfRecalcRetry {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态（恒 1） */
    private String state;
    /** 考核表 ID */
    private String sheetid;
    /** 周期 ID（冗余，供强停/删除按周期收口） */
    private String cycleid;
    /** 已自动重试次数（0~5，耗尽转待人工） */
    private Integer retrycount;
    /** 重试态：1待重试 2待人工 */
    private String rstatus;
    /** 上次失败摘要（截断 512） */
    private String lasterror;
    /** 下次允许重试时刻 yyyyMMddHHmmss */
    private String nextretrytime;
    /** 活跃标记=SHEETID；待人工置 NULL（uk 多 NULL 不互斥） */
    private String activeguard;
}
