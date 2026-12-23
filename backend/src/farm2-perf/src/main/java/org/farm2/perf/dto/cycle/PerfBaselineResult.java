package org.farm2.perf.dto.cycle;

import lombok.Data;

/** 评价收口生成基线的结果摘要。 */
@Data
public class PerfBaselineResult {
    private String cycleId;
    private Integer resultRev;
    private Integer sheetCount;
    private Integer pendingCount;
    private Integer versionCount;
    private String extHash;
}
