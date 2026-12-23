package org.farm2.perf.dto.cycle;

import lombok.Data;
import org.farm2.perf.domain.PerfRversion;
import org.farm2.perf.domain.PerfRversionItem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 校准版本只读详情：主记录、全场影响与四份完整前后快照。 */
@Data
public class PerfCalibrationVersionDetail {
    private PerfRversion version;
    private List<PerfRversionItem> items = new ArrayList<>();
    /** BEFOREINPUT/AFTERINPUT/BEFORERESULT/AFTERRESULT */
    private Map<String, Object> snapshots = new LinkedHashMap<>();
}
