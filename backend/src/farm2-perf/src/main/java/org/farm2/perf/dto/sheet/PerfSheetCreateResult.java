package org.farm2.perf.dto.sheet;

import lombok.Data;

import java.util.List;

/**
 * 花名册补建结果（P4-F1-5）。
 *
 * @author farm2-perf
 */
@Data
public class PerfSheetCreateResult {

    private int sheetCount;
    private int raterListRows;
    private int resolveFailRows;
    /** F2b-2 开窗中评价组内补物化的评价任务数（真人+NONE 占位） */
    private int etaskAdded;
    /** 已关窗（WSTATE=3）被跳过名单同步的 360 组名清单 */
    private List<String> skippedGroups = List.of();
}
