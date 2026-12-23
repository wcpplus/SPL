package org.farm2.perf.service;

import org.farm2.perf.domain.PerfRecalcRetry;

import java.util.List;

/**
 * 重算失败自动重试队列服务（F5，D-82）。
 *
 * <p>与 perf_audit 的 RECALC_FAIL 职责区分：审计=只追加合规历史，本队列=运维操作态
 * （单活跃行、退避重试、成功/强停/删除物理清行）。
 *
 * @author farm2-perf
 */
public interface PerfRecalcRetryServiceInter {

    /**
     * 失败入队（独立 REQUIRES_NEW 事务，死锁/连接断类外层事务坏死也能落队）。
     * 同表活跃行已存在则 upsert 刷新（次数不累加）；实现自身吞异常，绝不破坏 D-27 失败不外抛承诺。
     */
    void enqueue(String sheetId, String cycleId, String error);

    /** 到期待重试行（批 50），供重试扫描器逐行处理 */
    List<PerfRecalcRetry> findDue();

    /**
     * 一次重试后的收口：行已被成功路径删除=无事发生；仍在则次数+1，
     * 达上限转待人工，否则按退避序列刷新下次时刻。错误摘要沿用行内 LASTERROR
     * （recalc 契约 D-27 不外抛，扫描器拿不到新异常对象）。
     */
    void applyRetryOutcome(String retryId);

    /** 重算成功清活跃行（待人工历史行不触碰） */
    void clearOnSuccess(String sheetId);

    /** 周期强停/删除收口：物理清该周期全部活跃行 */
    void deleteActiveByCycle(String cycleId);

    /** 物理删除周期专用：连 RSTATUS=2 待人工历史行也全部清除 */
    void deleteAllByCycle(String cycleId);
}
