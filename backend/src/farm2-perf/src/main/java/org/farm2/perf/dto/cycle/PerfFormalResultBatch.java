package org.farm2.perf.dto.cycle;

import lombok.Data;
import org.farm2.perf.engine.grade.RosterGradeContext;
import org.farm2.perf.engine.model.Scheme;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 一次全场正式 evaluate+derive 的内存产物，基线、校准与申诉共用。 */
@Data
public class PerfFormalResultBatch {
    private Scheme scheme;
    private PerfResultExternalFacts externalFacts;
    private List<RosterGradeContext.Member> members = new ArrayList<>();
    /** objkey → 本次完整人工输入及外部参数快照 */
    private Map<String, Map<String, Object>> inputs = new LinkedHashMap<>();
}
