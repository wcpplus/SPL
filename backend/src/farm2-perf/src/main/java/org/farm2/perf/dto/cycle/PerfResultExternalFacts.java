package org.farm2.perf.dto.cycle;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * RESULTEXTJSON 的强类型模型：评价收口时采用的外部周期、实例分和逐人参数事实。
 * 列表保留 CONFJSON 的配置顺序与实例时序，保证聚合结果和指纹可重复。
 */
@Data
public class PerfResultExternalFacts {

    private int version = 1;
    /** objkey → 本人外部事实 */
    private Map<String, PersonFacts> persons = new LinkedHashMap<>();

    public static PerfResultExternalFacts empty() {
        return new PerfResultExternalFacts();
    }

    @Data
    public static class PersonFacts {
        private List<RefFact> refs = new ArrayList<>();
        private List<ParamFact> params = new ArrayList<>();
    }

    @Data
    public static class RefFact {
        private String groupId;
        private String prokey;
        private String instaggr;
        private String missingPolicy;
        private boolean missing;
        private List<Instance> instances = new ArrayList<>();
        /** 按本引用行 INSTAGGR 聚合的结果；missing 时为 null */
        private BigDecimal aggregatedValue;
    }

    @Data
    public static class ParamFact {
        private String key;
        private String refProjectId;
        private String instaggr;
        private String missingPolicy;
        private boolean missing;
        private List<Instance> instances = new ArrayList<>();
        /** 实际聚合值；missing 时为 null，由引擎按 zero/block 策略处置 */
        private BigDecimal value;
    }

    @Data
    public static class Instance {
        private String cycleId;
        private String cycleName;
        private String endDate;
        private String publishTime;
        private BigDecimal totalScore;
    }
}
