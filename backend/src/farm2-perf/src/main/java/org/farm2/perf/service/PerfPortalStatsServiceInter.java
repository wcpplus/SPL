package org.farm2.perf.service;

import org.farm2.perf.dto.cycle.PortalCockpitStats;
import org.farm2.perf.dto.cycle.PortalCycleTrendPoint;
import org.farm2.perf.dto.cycle.PortalPublishedCyclePoint;
import org.farm2.perf.dto.cycle.PortalSheetStateCount;

import java.util.List;

/**
 * P6-4 绩效驾驶舱全局管理统计（在途周期口径）。
 * 只做只读聚合，门户 PORTAL_PERF 视图装配调用；不写业务数据、不发事件。
 *
 * @author SPL
 */
public interface PerfPortalStatsServiceInter {

    /** 一次性取齐驾驶舱 KPI 原始计数（覆盖/确认/评价/申诉）。 */
    PortalCockpitStats loadCockpitStats();

    /** 最近 N 个周期趋势点（参与人次＋平均分），按考核期间时间正序返回供画图。 */
    List<PortalCycleTrendPoint> loadCycleTrend(int limit);

    /** 在途周期内考核表按 SSTATE 表态的分布（只含有行的状态）。 */
    List<PortalSheetStateCount> loadSheetStateDistribution();

    /** 最近出结果的已发布未归档周期（按发布时刻倒序，限 limit 个）。 */
    List<PortalPublishedCyclePoint> loadPublishedCycles(int limit);
}
