package org.farm2.perf.analysis.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** P6-3 第 2 刀：结果调整对比，三种口径共用同一批正常正式参与人。 */
@Data
public class PerfAnalysisAdjustment {
    public static final String SCOPE_FULL = "FULL";
    public static final String SCOPE_CALIBRATION = "CALIBRATION";
    public static final String SCOPE_APPEAL = "APPEAL";

    private String cycleId;
    private boolean noGrade;
    /** 正常正式参与人数，不含特殊处理。 */
    private long participantCount;
    /** 特殊处理人员只单列，不进入等次迁移。 */
    private long specialCount;
    /** 校准前基线到实际最终结果，含已办结申诉造成的变化。 */
    private View full = View.of(SCOPE_FULL);
    /** 校准前基线到最后一次校准，不含申诉。 */
    private View calibration = View.of(SCOPE_CALIBRATION);
    /** 最后一次校准到申诉处理后的最终结果；未受申诉影响者保持校准值。 */
    private View appeal = View.of(SCOPE_APPEAL);

    @Data
    public static class View {
        private String scope;
        private long participantCount;
        private long changeCount;
        private long upCount;
        private long downCount;
        private long enterGradeCount;
        private long exitGradeCount;
        private long unchangedCount;
        private List<GradeOption> columns = new ArrayList<>();
        private List<Row> rows = new ArrayList<>();

        public static View of(String scope) {
            View view = new View();
            view.setScope(scope);
            return view;
        }
    }

    @Data
    public static class GradeOption {
        /** 正常冻结等次 key；真实 NONE 也是正常 key。未定档时 key=null 且 ungraded=true。 */
        private String key;
        private String name;
        private boolean ungraded;

        public GradeOption() {
        }

        public GradeOption(String key, String name, boolean ungraded) {
            this.key = key;
            this.name = name;
            this.ungraded = ungraded;
        }
    }

    @Data
    public static class Row {
        private GradeOption from;
        private long totalCount;
        private List<Cell> cells = new ArrayList<>();
    }

    @Data
    public static class Cell {
        private GradeOption to;
        private long count;
        /** 占该行起点人数的比例，0~100 四位小数；行人数为 0 时为 null。 */
        private BigDecimal percentage;
        /** UP/DOWN/ENTER_GRADE/EXIT_GRADE/UNCHANGED。 */
        private String direction;
    }
}
