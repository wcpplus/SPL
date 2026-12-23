package org.farm2.perf.dto.cycle;

import lombok.Data;
import org.farm2.perf.domain.PerfRversion;

/** 个人版本时间线条目：自己的主版本，或他人主版本中影响自己的联动版本。 */
@Data
public class PerfCalibrationVersionEntry {
    private PerfRversion version;
    /** MAIN=本人主版本；LINK=他人主版本中的本人联动明细 */
    private String relation;
    private String sourceSheetId;
    private String sourceObjname;
}
