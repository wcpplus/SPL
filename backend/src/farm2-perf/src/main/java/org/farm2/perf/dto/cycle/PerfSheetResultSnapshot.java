package org.farm2.perf.dto.cycle;

import lombok.Data;
import org.farm2.perf.engine.model.EngineOutput;

/** perf_sheet.RESULTJSON：基线冻结的人员事实、应出分判定和当前完整结果解释。 */
@Data
public class PerfSheetResultSnapshot {
    private boolean resigned;
    private boolean expectedResult;
    /** NORMAL_REQUIRED/EXEMPT/RESIGNED */
    private String expectedReason;
    /** NOGRADE=0 时除总分外还必须有最终等次 */
    private boolean gradeRequired;
    /** NOGRADE=1 且全根无计分指标时允许无总分的纯记录项目 */
    private boolean pureRecordProject;
    /** 完整结果与时间线所在版本；RESULTJSON 本体只保留轻量判定 */
    private String resultVersionId;
    private EngineOutput output;
}
