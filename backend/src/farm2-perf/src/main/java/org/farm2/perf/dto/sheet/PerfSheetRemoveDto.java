package org.farm2.perf.dto.sheet;

import lombok.Data;

import java.util.List;

/**
 * 花名册移除（P4-F1-5，详设 §5.3/§6.3.4）：CSTATE∈{2,3,4} 且逐表零 score；
 * 模型 B（2026-11-07）：仅级联物理删本人 etask/rater_list/dynitem/checkin/keyevent/resolve_fail
 * + sheet 本身（七表），其作为评价人的任务与他人 360 名单候选行全部保留。
 *
 * @author farm2-perf
 */
@Data
public class PerfSheetRemoveDto {

    private String cycleid;
    private List<String> sheetids;
}
