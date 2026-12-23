package org.farm2.perf.analysis.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** 冻结分组计算段 × 等次矩阵；一人只进入实际结果证据所属的一个计算段。 */
@Data
public class PerfAnalysisDistribution {
    private String cycleId;
    private boolean noGrade;
    private String segmentKey;
    private List<SegmentItem> segments = new ArrayList<>();
    private long specialCount;
    private long ungroupedCount;
    private List<GradeItem> grades = new ArrayList<>();
    private List<Row> rows = new ArrayList<>();
    private Row totals;

    @Data
    public static class GradeItem {
        private String key;
        private String name;
        private int sort;

        public GradeItem() {
        }

        public GradeItem(String key, String name, int sort) {
            this.key = key;
            this.name = name;
            this.sort = sort;
        }
    }

    @Data
    public static class SegmentItem {
        private String key;
        private String name;

        public SegmentItem() {
        }

        public SegmentItem(String key, String name) {
            this.key = key;
            this.name = name;
        }
    }

    @Data
    public static class Row {
        /** 定档引擎写入当前结果证据的真实段键。 */
        private String segmentKey;
        private String segmentName;
        private long participantCount;
        private long gradedCount;
        private long ungradedCount;
        private List<Cell> cells = new ArrayList<>();
    }

    @Data
    public static class Cell {
        private String gradeKey;
        private long count;
        private long denominator;
        /** 0~100 的百分比，四位小数；分母为 0 时返回 null。 */
        private BigDecimal percentage;

        public Cell() {
        }

        public Cell(String gradeKey, long count, long denominator, BigDecimal percentage) {
            this.gradeKey = gradeKey;
            this.count = count;
            this.denominator = denominator;
            this.percentage = percentage;
        }
    }
}
