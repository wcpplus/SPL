package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfAppealMapper;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.dto.cycle.PortalCockpitStats;
import org.farm2.perf.dto.cycle.PortalCycleTrendPoint;
import org.farm2.perf.dto.cycle.PortalPublishedCyclePoint;
import org.farm2.perf.dto.cycle.PortalSheetStateCount;
import org.farm2.perf.service.PerfPortalStatsServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 绩效驾驶舱全局管理统计装配：窄聚合 SQL 各归其表 Mapper，本服务只做取值与类型归一。
 * MyBatis Map 下 COUNT/SUM 可能返回 Long/BigInteger/BigDecimal，统一经 Number 转 int，null 归 0。
 *
 * @author SPL
 */
@Service
public class PerfPortalStatsServiceImpl implements PerfPortalStatsServiceInter {

    /** 趋势图最多取的周期数，防异常入参拖垮查询 */
    private static final int MAX_TREND_POINTS = 12;

    @Autowired
    private PerfSheetMapper perfSheetMapper;
    @Autowired
    private PerfEtaskMapper perfEtaskMapper;
    @Autowired
    private PerfAppealMapper perfAppealMapper;
    @Autowired
    private PerfCycleMapper perfCycleMapper;

    @Override
    public PortalCockpitStats loadCockpitStats() {
        PortalCockpitStats stats = new PortalCockpitStats();

        Map<String, Object> sheetStats = perfSheetMapper.countPortalSheetStats();
        stats.setCoveredSheetCount(intVal(sheetStats.get("total")));
        stats.setConfirmedSheetCount(intVal(sheetStats.get("confirmed")));
        stats.setCoveredUserCount(intVal(sheetStats.get("coveredUsers")));

        Map<String, Object> etaskStats = perfEtaskMapper.countPortalEtaskStats();
        stats.setTotalEtaskCount(intVal(etaskStats.get("total")));
        stats.setSubmittedEtaskCount(intVal(etaskStats.get("submitted")));

        Map<String, Object> appealStats = perfAppealMapper.countPortalAppealStats();
        int receive = intVal(appealStats == null ? null : appealStats.get("receiveCnt"));
        int handle = intVal(appealStats == null ? null : appealStats.get("handleCnt"));
        stats.setPendingReceiveCount(receive);
        stats.setPendingHandleCount(handle);
        //总数=两档之和，一次查询避免两次计数结果漂移
        stats.setPendingAppealCount(receive + handle);
        return stats;
    }

    @Override
    public List<PortalCycleTrendPoint> loadCycleTrend(int limit) {
        int safeLimit = limit <= 0 ? MAX_TREND_POINTS : Math.min(limit, MAX_TREND_POINTS);
        //SQL 按考核期间倒序取最近 N 条，反转为时间正序（左旧右新）供前端直接画折线
        List<PortalCycleTrendPoint> points = perfCycleMapper.selectPortalCycleTrend(safeLimit);
        if (points == null || points.isEmpty()) {
            return Collections.emptyList();
        }
        Collections.reverse(points);
        return points;
    }

    @Override
    public List<PortalSheetStateCount> loadSheetStateDistribution() {
        List<PortalSheetStateCount> rows = perfSheetMapper.selectPortalSheetStateDistribution();
        return rows == null ? Collections.emptyList() : rows;
    }

    @Override
    public List<PortalPublishedCyclePoint> loadPublishedCycles(int limit) {
        int safeLimit = limit <= 0 ? 6 : Math.min(limit, 12);
        List<PortalPublishedCyclePoint> rows = perfCycleMapper.selectPortalPublishedCycles(safeLimit);
        return rows == null ? Collections.emptyList() : rows;
    }

    /** MyBatis 聚合数值统一转 int，null 归 0 */
    private int intVal(Object v) {
        return v == null ? 0 : ((Number) v).intValue();
    }
}
