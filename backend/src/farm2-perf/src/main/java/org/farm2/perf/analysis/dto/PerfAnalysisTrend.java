package org.farm2.perf.analysis.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * P6-3 第 3 刀：同项目已发布历史周期趋势，所有周期保留自己的冻结等次定义。
 * 图例以最新已发布周期（与入口周期无关）的冻结等次为基准按 key 对齐：
 * 最新方案新增档在老周期留空、已取消档不进图例、同 key 改名只标记不拦截。
 */
@Data
public class PerfAnalysisTrend {
    private String cycleId;
    private String projectId;
    private String projectName;
    /** 最新周期为定档项目时=true（结构图可展示）；最新周期不定档时=false，仅展示平均分与人数趋势。 */
    private boolean comparable;
    private String structureMessage;
    /** comparable=true 时的图例：最新周期的冻结等次（名称取最新周期，各周期提示仍使用自己的冻结名称）。 */
    private List<GradeItem> structureGrades = new ArrayList<>();
    private List<CyclePoint> cycles = new ArrayList<>();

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
    public static class GradeValue {
        private String key;
        private String name;
        private int sort;
        private long count;
        /** 等次人数÷本周期进入定档人数，0~100 四位小数；分母为 0 时 null。 */
        private BigDecimal percentage;
        /** 同 key 在本周期的冻结名称与最新周期名称不一致时=true；按 key 仍视为同一维度，只提示不拦截。 */
        private boolean renamed;
    }

    @Data
    public static class CyclePoint {
        private String cycleId;
        private String cycleName;
        private String beginDate;
        private String endDate;
        private String publishTime;
        private boolean current;
        private boolean noGrade;
        private long participantCount;
        private Long gradedCount;
        private long scoreCount;
        private long specialCount;
        private BigDecimal averageScore;
        private Long participantDelta;
        private BigDecimal averageScoreDelta;
        /** 各周期自己的全量冻结等次与实际人数；含最新方案已取消、不进图例的旧档，不定档周期为空列表。 */
        private List<GradeValue> grades = new ArrayList<>();
    }
}
