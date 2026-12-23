package org.farm2.perf.analysis.dto;

import lombok.Data;

import java.math.BigDecimal;

/** P6-3 当前已发布周期首屏摘要。数值均为小驼峰正式 DTO。 */
@Data
public class PerfAnalysisOverview {
    private String cycleId;
    private String cycleName;
    private String projectId;
    private String projectName;
    private String beginDate;
    private String endDate;
    private String publishTime;
    private boolean noGrade;

    private long participantCount;
    private long scoreCount;
    private long specialCount;
    /** 不定档项目为 null；其余为进入正常等次的人数。 */
    private Long gradedCount;
    /** 仅非空总分参与，四位小数 HALF_UP；无分数为 null。 */
    private BigDecimal averageScore;

    private String previousCycleId;
    private String previousCycleName;
    private Long previousParticipantCount;
    private Long participantDelta;
    private BigDecimal previousAverageScore;
    private BigDecimal averageScoreDelta;

    /** 以下校准字段在不定档项目均为 null。 */
    private Long calibrationParticipantCount;
    private Long changeCount;
    private Long upCount;
    private Long downCount;
    private Long enterGradeCount;
    private Long exitGradeCount;
    private Long unchangedCount;
}
