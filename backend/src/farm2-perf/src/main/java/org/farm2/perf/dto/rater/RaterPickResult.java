package org.farm2.perf.dto.rater;

import lombok.Data;

/**
 * 圈定/回避写操作结果（F2b-2 起替代纯整数返回）：名单变更行数 + 同事务任务对账摘要。
 * changed=0 表示幂等无变更（此时 reconcile 也为空摘要）。
 *
 * @author farm2-perf
 */
@Data
public class RaterPickResult {

    /** 名单实际变更行数 */
    private int changed;

    /** 评价任务对账摘要（无开窗中引用组时各计数为 0） */
    private ReconcileSummary reconcile = new ReconcileSummary();

    public RaterPickResult() {
    }

    public RaterPickResult(int changed, ReconcileSummary reconcile) {
        this.changed = changed;
        this.reconcile = reconcile == null ? new ReconcileSummary() : reconcile;
    }
}
