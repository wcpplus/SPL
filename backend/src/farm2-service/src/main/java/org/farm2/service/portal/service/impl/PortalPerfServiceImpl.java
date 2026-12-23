package org.farm2.service.portal.service.impl;

import org.farm2.perf.dto.cycle.PortalCockpitStats;
import org.farm2.perf.dto.cycle.PortalCycleTrendPoint;
import org.farm2.perf.dto.cycle.PortalPublishedCyclePoint;
import org.farm2.perf.dto.cycle.PortalSheetStateCount;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dto.interview.InterviewPendingCycleCount;
import org.farm2.perf.service.PerfInterviewServiceInter;
import org.farm2.perf.service.PerfPortalStatsServiceInter;
import org.farm2.service.portal.dto.PageResultDto;
import org.farm2.service.portal.dto.PortalCycleTrendDto;
import org.farm2.service.portal.dto.PortalPerfCycleQueryDto;
import org.farm2.service.portal.dto.PortalPerfCycleRowDto;
import org.farm2.service.portal.dto.PortalPerfStageDto;
import org.farm2.service.portal.dto.PortalPerfSummaryDto;
import org.farm2.service.portal.dto.PortalPublishedCycleDto;
import org.farm2.service.portal.dto.PortalSheetStateDto;
import org.farm2.service.portal.service.PortalHrService;
import org.farm2.service.portal.service.PortalPerfService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 绩效驾驶舱装配（P6-4 第三刀，2026-12 重设计为管理者全局视角）。
 * 全局管理 KPI 走 farm2-perf 的 PerfPortalStatsService（三条窄聚合 SQL），
 * 六档阶段分布与周期分页复用 PortalHrService 的 E3/E4 装配内核（门控在 Controller，Bean 互调安全）。
 * 本类不写 SQL、不含任何本人待办口径。
 *
 * @author SPL
 */
@Service
public class PortalPerfServiceImpl implements PortalPerfService {

    /** 公示中周期的阶段码 */
    private static final String STAGE_PUBLICITY = "6";
    /** 周期趋势图取最近多少个周期 */
    private static final int TREND_LIMIT = 8;
    /** "最近出结果的周期"列表条数 */
    private static final int PUBLISHED_LIMIT = 6;

    @Autowired
    private PerfPortalStatsServiceInter perfPortalStatsService;
    @Autowired
    private PerfInterviewServiceInter perfInterviewService;
    @Autowired
    private PortalHrService portalHrService;
    @Autowired
    private HrEmpStatusClassifier empStatusClassifier;

    @Override
    public PortalPerfSummaryDto buildSummary() {
        //六档阶段（服务层固定补零排序），玫瑰图/漏斗图共用，并派生进行中总数与公示中数
        List<PortalPerfStageDto> stages = portalHrService.buildPerfStage();
        int activeCycleCount = stages.stream().mapToInt(PortalPerfStageDto::getCount).sum();
        int publicityCycleCount = stages.stream()
                .filter(s -> STAGE_PUBLICITY.equals(s.getStage()))
                .mapToInt(PortalPerfStageDto::getCount).sum();

        PortalCockpitStats stats = perfPortalStatsService.loadCockpitStats();

        //在职员工总数与 HR 驾驶舱同源（试用 1＋正式 2，含正式推定），作为员工覆盖率分母
        HrEmpStatusClassifier.Snapshot snap = empStatusClassifier.load();
        int activeEmployeeCount = (int) snap.statusCodes().values().stream()
                .filter(c -> HrEmpStatusClassifier.STATUS_PROBATION.equals(c)
                        || HrEmpStatusClassifier.STATUS_REGULAR.equals(c))
                .count();

        PortalPerfSummaryDto dto = new PortalPerfSummaryDto();
        dto.setStages(stages);
        dto.setActiveCycleCount(activeCycleCount);
        dto.setPublicityCycleCount(publicityCycleCount);
        dto.setCoveredSheetCount(stats.getCoveredSheetCount());
        dto.setActiveEmployeeCount(activeEmployeeCount);
        dto.setCoveredUserCount(stats.getCoveredUserCount());
        dto.setCoverageRate(percent(stats.getCoveredUserCount(), activeEmployeeCount));
        dto.setConfirmRate(percent(stats.getConfirmedSheetCount(), stats.getCoveredSheetCount()));
        dto.setEtaskCompletionRate(
                percent(stats.getSubmittedEtaskCount(), stats.getTotalEtaskCount()));
        dto.setPendingAppealCount(stats.getPendingAppealCount());
        dto.setPendingReceiveCount(stats.getPendingReceiveCount());
        dto.setPendingHandleCount(stats.getPendingHandleCount());
        //待办点评面谈（含点评人空缺缺口）：复用 P6-9 按周期 GROUP BY 的窄查询，跨周期求和；
        //口径只含已发布非归档周期，与 HR 待办组副标题报数同源
        dto.setPendingInterviewCount(perfInterviewService.pendingCountByCycle().stream()
                .mapToInt(InterviewPendingCycleCount::getCount).sum());

        //周期趋势（参与人次＋各周期覆盖率）与考核表状态分布。
        //历史时点在职数无快照，各周期覆盖率统一以当前在职总数为分母，文案在前端说明
        List<PortalCycleTrendDto> trend = new ArrayList<>();
        for (PortalCycleTrendPoint p : perfPortalStatsService.loadCycleTrend(TREND_LIMIT)) {
            PortalCycleTrendDto t = new PortalCycleTrendDto();
            t.setCycleId(p.getCycleId());
            t.setCycleName(p.getCycleName());
            t.setCstate(p.getCstate());
            t.setBeginDate(p.getBeginDate());
            t.setEndDate(p.getEndDate());
            t.setMemberCount(p.getMemberCount());
            t.setCoverageRate(percent(p.getMemberCount(), activeEmployeeCount));
            trend.add(t);
        }
        dto.setCycleTrend(trend);

        List<PortalSheetStateDto> stateDist = new ArrayList<>();
        for (PortalSheetStateCount c : perfPortalStatsService.loadSheetStateDistribution()) {
            PortalSheetStateDto d = new PortalSheetStateDto();
            d.setSstate(c.getSstate());
            d.setCount(c.getCount());
            stateDist.add(d);
        }
        dto.setSheetStates(stateDist);

        List<PortalPublishedCycleDto> publishedCycles = new ArrayList<>();
        for (PortalPublishedCyclePoint p : perfPortalStatsService.loadPublishedCycles(PUBLISHED_LIMIT)) {
            PortalPublishedCycleDto d = new PortalPublishedCycleDto();
            d.setCycleId(p.getCycleId());
            d.setCycleName(p.getCycleName());
            d.setProjectName(p.getProjectName());
            d.setBeginDate(p.getBeginDate());
            d.setEndDate(p.getEndDate());
            d.setPublishTime(p.getPublishTime());
            d.setMemberCount(p.getMemberCount());
            publishedCycles.add(d);
        }
        dto.setPublishedCycles(publishedCycles);
        return dto;
    }

    @Override
    public PageResultDto<PortalPerfCycleRowDto> pagePerfCycles(PortalPerfCycleQueryDto query) {
        //PORTAL_PERF 门控版本的 E4：同一 farm2-perf 内核，固定谓词在 SQL 内写死，门户层无法放宽
        return portalHrService.pagePerfCycles(query == null ? new PortalPerfCycleQueryDto() : query);
    }

    /** 百分比四舍五入；分母为 0 归 0，避免除零 */
    private int percent(int part, int total) {
        if (total <= 0) {
            return 0;
        }
        return Math.round(part * 100f / total);
    }
}
