package org.farm2.perf.treview.utils;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 轴配置（AXISXJSON/AXISYJSON 反序列化模型，大 JSON 列方案）。
 * 纯命名档轴 bindCycle=false、cycleId=NONE、gradePool 空、各 bin.bindGrades 空。
 *
 * @author farm2-perf
 */
@Data
public class AxisConfig {
    /** 是否绑定周期自动定位 */
    private boolean bindCycle;
    /** 绑定周期 ID，不绑=NONE */
    private String cycleId;
    /** 绑定周期等次全集快照（解绑后仅展示用） */
    private List<GradeOption> gradePool = new ArrayList<>();
    /** 轴档（2~6 个） */
    private List<AxisBin> bins = new ArrayList<>();

    @Data
    public static class GradeOption {
        private String gradeKey;
        private String gradeName;
    }

    @Data
    public static class AxisBin {
        /** 轴档身份（生成矩阵后锁定不可变，TR-34） */
        private String binId;
        private String binName;
        /** 同轴内从 1 起的位次（避用 LEVEL 保留字） */
        private Integer sortCode;
        /** 绑定等次 key 集合；纯命名档为空数组（空筐档） */
        private List<String> bindGrades = new ArrayList<>();
        /** 配额类型：0不限、1按人数、2按比例 */
        private String quotaType;
        /** 配额值（人数或比例数值），不限为 null */
        private java.math.BigDecimal quotaValue;
    }
}
