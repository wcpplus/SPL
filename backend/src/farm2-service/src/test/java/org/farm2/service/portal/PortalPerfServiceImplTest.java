package org.farm2.service.portal;

import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dto.cycle.PortalCockpitStats;
import org.farm2.perf.dto.cycle.PortalCycleTrendPoint;
import org.farm2.perf.dto.cycle.PortalPublishedCyclePoint;
import org.farm2.perf.dto.cycle.PortalSheetStateCount;
import org.farm2.perf.dto.interview.InterviewPendingCycleCount;
import org.farm2.perf.service.PerfInterviewServiceInter;
import org.farm2.perf.service.PerfPortalStatsServiceInter;
import org.farm2.service.portal.dto.PageResultDto;
import org.farm2.service.portal.dto.PortalPerfCycleQueryDto;
import org.farm2.service.portal.dto.PortalPerfCycleRowDto;
import org.farm2.service.portal.dto.PortalPerfStageDto;
import org.farm2.service.portal.dto.PortalPerfSummaryDto;
import org.farm2.service.portal.service.PortalHrService;
import org.farm2.service.portal.service.impl.PortalPerfServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * P6-4 第三刀 E5（重设计·管理者视角）：绩效驾驶舱装配口径。
 * 统计正确性归 farm2-perf 各 Mapper 单测与真机 SQL，本类锁装配：
 * 六档求和/公示档提取、各率百分比与除零兜底、员工覆盖率（在职分母与 HR 同源）、分页 null 兜底。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PortalPerfServiceImplTest {

    @Mock
    private PerfPortalStatsServiceInter perfPortalStatsService;
    @Mock
    private PerfInterviewServiceInter perfInterviewService;
    @Mock
    private PortalHrService portalHrService;
    @Mock
    private HrEmpStatusClassifier empStatusClassifier;
    @Mock
    private HrEmpStatusClassifier.Snapshot snapshot;
    @InjectMocks
    private PortalPerfServiceImpl service;

    /** 默认在职 20 人（3 试用＋17 正式），与 HR 驾驶舱在职口径同源 */
    @BeforeEach
    void stubActiveEmployees() {
        Map<String, String> codes = new HashMap<>();
        for (int i = 0; i < 20; i++) {
            codes.put("u" + i, i < 3 ? HrEmpStatusClassifier.STATUS_PROBATION
                    : HrEmpStatusClassifier.STATUS_REGULAR);
        }
        when(empStatusClassifier.load()).thenReturn(snapshot);
        when(snapshot.statusCodes()).thenReturn(codes);
    }

    @Test
    void summary_aggregatesManagementKpis() {
        //六档仅部分有值：2→2、4→3、6→1、7→1，求和=7；公示档(6)=1
        List<PortalPerfStageDto> stages = List.of(
                new PortalPerfStageDto("2", "确认中", 2),
                new PortalPerfStageDto("3", "执行中", 0),
                new PortalPerfStageDto("4", "评价中", 3),
                new PortalPerfStageDto("5", "校准中", 0),
                new PortalPerfStageDto("6", "公示中", 1),
                new PortalPerfStageDto("7", "已发布", 1));
        when(portalHrService.buildPerfStage()).thenReturn(stages);

        PortalCockpitStats stats = new PortalCockpitStats();
        stats.setCoveredSheetCount(10);
        stats.setConfirmedSheetCount(8);   //确认率 80%
        stats.setTotalEtaskCount(20);
        stats.setSubmittedEtaskCount(15);  //评价完成率 75%
        stats.setPendingAppealCount(3);
        stats.setPendingReceiveCount(1);
        stats.setPendingHandleCount(2);
        stats.setCoveredUserCount(15);     //覆盖 15 人 / 在职 20 人 = 75%
        when(perfPortalStatsService.loadCockpitStats()).thenReturn(stats);
        //待办点评面谈按周期分组返回，装配端跨周期求和：2+3=5（含点评人空缺缺口口径）
        when(perfInterviewService.pendingCountByCycle()).thenReturn(List.of(
                new InterviewPendingCycleCount("c1", 2),
                new InterviewPendingCycleCount("c2", 3)));

        PortalPerfSummaryDto dto = service.buildSummary();

        assertEquals(7, dto.getActiveCycleCount());
        assertEquals(1, dto.getPublicityCycleCount());
        assertEquals(10, dto.getCoveredSheetCount());
        assertEquals(20, dto.getActiveEmployeeCount());
        assertEquals(15, dto.getCoveredUserCount());
        assertEquals(75, dto.getCoverageRate());
        assertEquals(80, dto.getConfirmRate());
        assertEquals(75, dto.getEtaskCompletionRate());
        assertEquals(3, dto.getPendingAppealCount());
        //申诉两档拆分：1 待受理 / 2 待处理，合计与总数一致
        assertEquals(1, dto.getPendingReceiveCount());
        assertEquals(2, dto.getPendingHandleCount());
        //面谈待办跨周期求和，不重不漏
        assertEquals(5, dto.getPendingInterviewCount());
        assertSame(stages, dto.getStages());
    }

    @Test
    void summary_zeroDenominators_ratesFallBackToZero() {
        when(portalHrService.buildPerfStage()).thenReturn(List.of());
        //在职快照也为空（分母 0），覆盖率须归 0 不抛除零
        when(snapshot.statusCodes()).thenReturn(Map.of());
        PortalCockpitStats empty = new PortalCockpitStats(); //全 0
        when(perfPortalStatsService.loadCockpitStats()).thenReturn(empty);

        PortalPerfSummaryDto dto = service.buildSummary();

        assertEquals(0, dto.getActiveCycleCount());
        assertEquals(0, dto.getPublicityCycleCount());
        assertEquals(0, dto.getCoveredSheetCount());
        assertEquals(0, dto.getActiveEmployeeCount());
        assertEquals(0, dto.getCoverageRate());
        //分母为 0 时不抛除零，两率归 0
        assertEquals(0, dto.getConfirmRate());
        assertEquals(0, dto.getEtaskCompletionRate());
        assertEquals(0, dto.getPendingAppealCount());
        //无分组行时面谈待办缺省 0（Mock 未桩返回空 List，生产端 DAO 同样返空表）
        assertEquals(0, dto.getPendingInterviewCount());
    }

    @Test
    void summary_mapsTrendAndSheetStateDistribution() {
        when(portalHrService.buildPerfStage()).thenReturn(List.of());
        when(perfPortalStatsService.loadCockpitStats()).thenReturn(new PortalCockpitStats());

        //趋势点：验证参与人次等字段透传（跨项目均分不可比，已无 averageScore 字段）
        PortalCycleTrendPoint p1 = new PortalCycleTrendPoint();
        p1.setCycleId("c1");
        p1.setCycleName("上期考核");
        p1.setCstate("7");
        p1.setMemberCount(6);
        PortalCycleTrendPoint p2 = new PortalCycleTrendPoint();
        p2.setCycleId("c2");
        p2.setCycleName("本期考核");
        p2.setCstate("2");
        p2.setMemberCount(5);
        when(perfPortalStatsService.loadCycleTrend(8)).thenReturn(List.of(p1, p2));

        PortalSheetStateCount sc = new PortalSheetStateCount();
        sc.setSstate("1");
        sc.setCount(11);
        when(perfPortalStatsService.loadSheetStateDistribution()).thenReturn(List.of(sc));

        PortalPerfSummaryDto dto = service.buildSummary();

        assertEquals(2, dto.getCycleTrend().size());
        assertEquals("c1", dto.getCycleTrend().get(0).getCycleId());
        assertEquals(6, dto.getCycleTrend().get(0).getMemberCount());
        assertEquals(5, dto.getCycleTrend().get(1).getMemberCount());
        //在职 20 人：6/20=30%、5/20=25%（历史时点在职无快照，统一按当前在职算）
        assertEquals(30, dto.getCycleTrend().get(0).getCoverageRate());
        assertEquals(25, dto.getCycleTrend().get(1).getCoverageRate());
        assertEquals(1, dto.getSheetStates().size());
        assertEquals("1", dto.getSheetStates().get(0).getSstate());
        assertEquals(11, dto.getSheetStates().get(0).getCount());
    }

    @Test
    void summary_mapsPublishedCycles() {
        when(portalHrService.buildPerfStage()).thenReturn(List.of());
        when(perfPortalStatsService.loadCockpitStats()).thenReturn(new PortalCockpitStats());

        PortalPublishedCyclePoint p = new PortalPublishedCyclePoint();
        p.setCycleId("pc1");
        p.setCycleName("2026Q3 考核");
        p.setProjectName("测试绩效");
        p.setPublishTime("20261001120000");
        p.setMemberCount(6);
        when(perfPortalStatsService.loadPublishedCycles(6)).thenReturn(List.of(p));

        PortalPerfSummaryDto dto = service.buildSummary();

        assertEquals(1, dto.getPublishedCycles().size());
        assertEquals("pc1", dto.getPublishedCycles().get(0).getCycleId());
        assertEquals("2026Q3 考核", dto.getPublishedCycles().get(0).getCycleName());
        assertEquals("测试绩效", dto.getPublishedCycles().get(0).getProjectName());
        assertEquals("20261001120000", dto.getPublishedCycles().get(0).getPublishTime());
        assertEquals(6, dto.getPublishedCycles().get(0).getMemberCount());
    }

    @Test
    void pagePerfCycles_nullBodyBecomesEmptyQueryAndPassesThrough() {
        PageResultDto<PortalPerfCycleRowDto> page = new PageResultDto<>(List.of(), 0, 1, 20);
        when(portalHrService.pagePerfCycles(any())).thenReturn(page);

        //null 入参（无 body）兜底为空查询，不抛 NPE
        assertSame(page, service.pagePerfCycles(null));
        verify(portalHrService).pagePerfCycles(any(PortalPerfCycleQueryDto.class));

        //正常入参原样透传，固定谓词由 farm2-perf SQL 兜底
        PortalPerfCycleQueryDto q = new PortalPerfCycleQueryDto();
        q.setCstate("6");
        when(portalHrService.pagePerfCycles(q)).thenReturn(page);
        assertSame(page, service.pagePerfCycles(q));
    }
}
