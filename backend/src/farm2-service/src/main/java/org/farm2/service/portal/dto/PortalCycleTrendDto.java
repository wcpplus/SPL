package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 驾驶舱周期趋势一个点（POST /api/portal/perf/summary 内 cycleTrend 元素）。
 * 时间正序（左旧右新）；只表达参与人次规模，跨项目均分不可比故不含平均分。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalCycleTrendDto {

    private String cycleId;
    private String cycleName;
    private String cstate;
    private String beginDate;
    private String endDate;
    /** 参与人次 */
    private int memberCount;
    /** 该周期员工覆盖率（百分比 0~100）=周期参与人次/当前在职总数；历史时点在职数无快照，统一按当前在职算 */
    private int coverageRate;
}
