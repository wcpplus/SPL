package org.farm2.perf.dto.rater;

import lombok.Data;

/**
 * 评价任务对账摘要（F2b-2）：一次名单联动或补建物化中 etask 与台账的实际动作计数。
 * 圈定端点随响应回传前端显影，同时作为周期级 ETASK_RECONCILE 审计的 after 载荷。
 *
 * @author farm2-perf
 */
@Data
public class ReconcileSummary {

    /** 补建的真人评价任务数（TSTATE=1） */
    private int added;

    /** 物理撤除的未交任务数（原 TSTATE=1） */
    private int removed;

    /** 新增 NONE 占位任务数（FAILSAFE=1 跳过，TSTATE=3） */
    private int placeholderAdded;

    /** 撤除的 NONE 占位任务数（跳过态消除） */
    private int placeholderRemoved;

    /** 关闭任务重开数（TSTATE 4→1，防御规则，当前开窗期不可达，常态为 0） */
    private int reopened;

    /** 自动废弃的台账行数（FSTATE=1 待处理 + FSTATE=3 系统跳过） */
    private int failDiscarded;

    /** 新登记的台账行数（转人工 FSTATE=1 / 系统跳过 FSTATE=3） */
    private int failAdded;

    /** 无任何动作（待开组/无引用单元/结果未变），前端不提示联动 */
    public boolean isEmpty() {
        return added == 0 && removed == 0 && placeholderAdded == 0 && placeholderRemoved == 0
                && reopened == 0 && failDiscarded == 0 && failAdded == 0;
    }

    /** 新增的评价任务总行数（真人+占位），补建结果 etaskAdded 用 */
    public int etaskCreated() {
        return added + placeholderAdded;
    }
}
