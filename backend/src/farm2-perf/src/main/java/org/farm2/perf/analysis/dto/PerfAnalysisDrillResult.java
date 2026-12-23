package org.farm2.perf.analysis.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 固定排序的个人结果分页。 */
@Data
public class PerfAnalysisDrillResult {
    private List<PerfAnalysisPerson> records = new ArrayList<>();
    private long total;
    private int page;
    private int pageSize;
    /** 仅 TREND 返回目标周期元信息，其他钻取类型为 null。 */
    private String cycleId;
    private String cycleName;
    private String beginDate;
    private String endDate;
    private String publishTime;
}
