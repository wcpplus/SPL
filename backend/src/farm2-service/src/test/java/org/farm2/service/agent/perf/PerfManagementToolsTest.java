package org.farm2.service.agent.perf;

import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.perf.analysis.dto.PerfAnalysisDistribution;
import org.farm2.perf.analysis.dto.PerfAnalysisOverview;
import org.farm2.perf.analysis.service.PerfAnalysisServiceInter;
import org.farm2.perf.dto.cycle.PortalCockpitStats;
import org.farm2.perf.dto.cycle.PortalPublishedCyclePoint;
import org.farm2.perf.service.PerfCycleServiceInter;
import org.farm2.perf.service.PerfPortalStatsServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 分析概览与驾驶舱工具：聚合口径、缺省周期、异常转话术。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfManagementToolsTest {

    @Mock
    private PerfAnalysisServiceInter analysisService;
    @Mock
    private PerfPortalStatsServiceInter portalStatsService;
    @Mock
    private PerfCycleServiceInter cycleService;

    private PerfAnalysisOverviewTool analysisTool;
    private PerfCockpitTool cockpitTool;
    private AiAgentToolContext ctx;

    @BeforeEach
    void setUp() {
        analysisTool = new PerfAnalysisOverviewTool(analysisService, portalStatsService);
        cockpitTool = new PerfCockpitTool(portalStatsService, cycleService);
        FarmUserContext user = new FarmUserContext();
        user.setLoginname("hr");
        ctx = new AiAgentToolContext(user, null);
    }

    @Test
    void overview_rendersCountsAverageAndGradeDistribution() {
        PerfAnalysisOverview o = new PerfAnalysisOverview();
        o.setCycleName("2026 上半年");
        o.setProjectName("年度考核");
        o.setParticipantCount(100);
        o.setScoreCount(98);
        o.setSpecialCount(2);
        o.setGradedCount(96L);
        o.setAverageScore(new BigDecimal("88.5000"));
        o.setChangeCount(5L);
        o.setUpCount(3L);
        o.setDownCount(2L);
        when(analysisService.overview("c1")).thenReturn(o);

        PerfAnalysisDistribution d = new PerfAnalysisDistribution();
        d.setNoGrade(false);
        d.setGrades(List.of(new PerfAnalysisDistribution.GradeItem("A", "优秀", 1)));
        PerfAnalysisDistribution.Row totals = new PerfAnalysisDistribution.Row();
        totals.setCells(List.of(new PerfAnalysisDistribution.Cell(
                "A", 10, 100, new BigDecimal("10.0000"))));
        d.setTotals(totals);
        when(analysisService.distribution("c1", null)).thenReturn(d);

        String out = analysisTool.execute("{\"cycleId\":\"c1\"}", ctx);
        assertTrue(out.contains("参与 100 人"));
        assertTrue(out.contains("平均分 88.5"));
        assertTrue(out.contains("校准净调整 5 人"));
        assertTrue(out.contains("优秀 10 人（10%）"));
        assertFalse(out.contains("张三"));
    }

    @Test
    void overview_defaultsToLatestPublished() {
        PortalPublishedCyclePoint p = new PortalPublishedCyclePoint();
        p.setCycleId("c9");
        when(portalStatsService.loadPublishedCycles(1)).thenReturn(List.of(p));
        PerfAnalysisOverview o = new PerfAnalysisOverview();
        o.setCycleName("最新周期");
        when(analysisService.overview("c9")).thenReturn(o);
        when(analysisService.distribution("c9", null)).thenReturn(new PerfAnalysisDistribution());

        String out = analysisTool.execute("{}", ctx);
        verify(analysisService).overview("c9");
        assertTrue(out.contains("最新周期"));
    }

    @Test
    void overview_exception_returnsPublishedOnlyHint() {
        when(analysisService.overview("c1")).thenThrow(new RuntimeException("SECRET_SQL"));
        String out = analysisTool.execute("{\"cycleId\":\"c1\"}", ctx);
        assertTrue(out.contains("尚未发布"));
        assertFalse(out.contains("SECRET_SQL"));
    }

    @Test
    void cockpit_rendersEightCountsAndStages() {
        PortalCockpitStats stats = new PortalCockpitStats();
        stats.setCoveredSheetCount(120);
        stats.setCoveredUserCount(110);
        stats.setConfirmedSheetCount(80);
        stats.setTotalEtaskCount(300);
        stats.setSubmittedEtaskCount(250);
        stats.setPendingAppealCount(7);
        stats.setPendingReceiveCount(3);
        stats.setPendingHandleCount(4);
        when(portalStatsService.loadCockpitStats()).thenReturn(stats);
        when(cycleService.countActiveGroupByCstate()).thenReturn(Map.of("2", 1, "4", 2, "7", 3));

        String out = cockpitTool.execute("{}", ctx);
        assertTrue(out.contains("120 张考核表，覆盖 110 名员工"));
        assertTrue(out.contains("250/300"));
        assertTrue(out.contains("未办结 7 件（待受理 3、处理中 4）"));
        assertTrue(out.contains("确认中 1"));
        assertTrue(out.contains("评价中 2"));
        assertTrue(out.contains("已发布 3"));
        assertTrue(out.contains("不含个人结果明细"));
    }
}
