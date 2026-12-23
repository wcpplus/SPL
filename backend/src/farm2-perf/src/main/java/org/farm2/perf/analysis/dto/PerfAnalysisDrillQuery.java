package org.farm2.perf.analysis.dto;

import lombok.Data;

import java.util.List;

/** DISTRIBUTION 与 CALIBRATION 共享受控分页契约，各类型只允许自己的筛选字段。 */
@Data
public class PerfAnalysisDrillQuery {
    private String drillType;
    /** 当前结果证据中的分组计算段键；仅 DISTRIBUTION 使用。 */
    private String segmentKey;
    /** 冻结等次 key 白名单；仅 DISTRIBUTION 使用。 */
    private List<String> gradeKeys;

    /** FULL/CALIBRATION/APPEAL；drillType=CALIBRATION 时必填。 */
    private String scope;
    /** UP/DOWN/ENTER_GRADE/EXIT_GRADE/UNCHANGED；与具体迁移对二选一。 */
    private String direction;
    private String fromGrade;
    private String toGrade;
    private Boolean fromUngraded;
    private Boolean toUngraded;

    /** TREND 钻取必填，必须是当前周期同项目的已发布历史周期。 */
    private String targetCycleId;

    private Integer page;
    private Integer pageSize;
}
