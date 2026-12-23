package org.farm2.perf.domain;

import lombok.Data;

/**
 * 考核表 → 未办结申诉数投影（P5-R3a，我的绩效列表富化列用）。
 * 未办结=ASTATE∈(1,2,3)，与 PerfAppealConstants.OPEN_ASTATES 同集合。
 *
 * @author farm2-perf
 */
@Data
public class AppealCountRow {
    /** 考核表 ID */
    private String sheetid;
    /** 该考核表未办结申诉工单数 */
    private Integer cnt;
}
