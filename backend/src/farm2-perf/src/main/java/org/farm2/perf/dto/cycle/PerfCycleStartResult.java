package org.farm2.perf.dto.cycle;

import lombok.Data;

/**
 * 周期启动结果（P4-F1-4）。
 *
 * @author farm2-perf
 */
@Data
public class PerfCycleStartResult {

    private String cycleId;
    private String cycleName;
    /** 周期态：2确认中/3执行中 */
    private String cstate;
    /** 考核表数 */
    private int sheetCount;
    /** 360 名单冻结行数 */
    private int raterListRows;
    /** 候选不足下限台账条数 */
    private int resolveFailCount;
    /** 窗口待开行数 */
    private int windowCount;
}
