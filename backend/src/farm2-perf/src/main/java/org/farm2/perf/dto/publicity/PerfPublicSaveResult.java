package org.farm2.perf.dto.publicity;

import lombok.Data;

/**
 * 公示名单全量保存结果（差集口径，与实际落库/审计行数严格一致）。
 *
 * @author farm2-perf
 */
@Data
public class PerfPublicSaveResult {
    /** 本次新入选行数 */
    private int added;
    /** 本次移出行数（物理删除） */
    private int removed;
    /** 保存后名单总行数 */
    private int total;

    public PerfPublicSaveResult() {
    }

    public PerfPublicSaveResult(int added, int removed, int total) {
        this.added = added;
        this.removed = removed;
        this.total = total;
    }
}
