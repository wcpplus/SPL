package org.farm2.perf.treview.dto;

import lombok.Data;
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.engine.model.Scheme;

/**
 * 人才盘点结果依据窄视图：只开放得分树需要的方案结构与当前结果，
 * 不外发完整考核表、原始评分行、校准版本、附件元数据等宽读字段。
 *
 * @author farm2-perf
 */
@Data
public class TreviewDrillSheetView {
    private String cycleId;
    private String cycleName;
    private String projectName;
    private String cstate;
    private Scheme scheme;
    private PerfSheetResultSnapshot result;
}
