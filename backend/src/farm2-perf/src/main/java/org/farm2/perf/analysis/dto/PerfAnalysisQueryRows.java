package org.farm2.perf.analysis.dto;

import lombok.Data;

import java.math.BigDecimal;

/** Mapper 内部窄行，不作为 HTTP 动态 Map 契约返回。 */
public final class PerfAnalysisQueryRows {
    private PerfAnalysisQueryRows() {
    }

    @Data
    public static class CycleAggregate {
        private String cycleId;
        private String cycleName;
        private String projectId;
        private String beginDate;
        private String endDate;
        private String publishTime;
        /** JSON_UNQUOTE 后的 true/false 或 1/0 文本，避免数据库布尔转换差异。 */
        private String noGradeFlag;
        /** 仅 project.gradeJson 的窄快照文本，不读取完整 CONFJSON。 */
        private String gradeJson;
        private long participantCount;
        private long gradedCount;
        private long scoreCount;
        private long specialCount;
        private BigDecimal scoreSum;
    }

    @Data
    public static class CycleGradeCount {
        private String cycleId;
        private String grade;
        private long count;
    }

    @Data
    public static class DistributionAggregate {
        private String segmentKey;
        private String orgId;
        private String orgName;
        private String postId;
        private String postName;
        private String grade;
        private long participantCount;
        private long gradedCount;
        private long ungradedCount;
    }

    @Data
    public static class FormalStatus {
        private long normalCount;
        private long specialCount;
    }

    @Data
    public static class AdjustmentFact {
        /** 评价收口基线 AFTERGRADE。 */
        private String baselineGrade;
        /** 最后一次校准 AFTERGRADE；从未被校准影响时等于基线。 */
        private String calibrationGrade;
        /** 当前正式结果，包含已办结申诉造成的变化。 */
        private String finalGrade;
        private long count;
    }

    @Data
    public static class GradePair {
        private String fromGrade;
        private String toGrade;
        private boolean fromUngraded;
        private boolean toUngraded;

        public GradePair() {
        }

        public GradePair(String fromGrade, String toGrade, boolean fromUngraded, boolean toUngraded) {
            this.fromGrade = fromGrade;
            this.toGrade = toGrade;
            this.fromUngraded = fromUngraded;
            this.toUngraded = toUngraded;
        }
    }

    @Data
    public static class PersonRow {
        private String sheetId;
        private String name;
        private String orgId;
        private String orgName;
        private String postId;
        private String postName;
        private BigDecimal totalScore;
        private String grade;
        private Integer rankNo;
        private Integer rosterSize;
        private String segmentKey;
        private String exemptType;

        // 结果调整钻取专用窄字段；分布钻取不使用。
        private BigDecimal baselineTotalScore;
        private String baselineGrade;
        private Integer baselineRankNo;
        private Integer baselineRosterSize;
        private String baselineSegmentKey;
        private BigDecimal calibrationTotalScore;
        private String calibrationGrade;
        private Integer calibrationRankNo;
        private Integer calibrationRosterSize;
        private String calibrationSegmentKey;
        private Integer calibrationImpactType;
        private Integer appealImpactType;
    }
}
