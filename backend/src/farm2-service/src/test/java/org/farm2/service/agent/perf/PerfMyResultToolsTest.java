package org.farm2.service.agent.perf;

import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.perf.dto.result.PerfMineHistoryPoint;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.dto.result.PerfMineResultView;
import org.farm2.perf.service.PerfResultServiceInter;
import org.farm2.perf.service.impl.PerfInterviewAiMaterialBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 我的结果/历史工具：登录收口、归档回落、异常文案不泄漏、排名口径与排序。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfMyResultToolsTest {

    @Mock
    private PerfResultServiceInter resultService;
    @Mock
    private PerfInterviewAiMaterialBuilder materialBuilder;

    private PerfMyResultTool resultTool;
    private PerfMyResultHistoryTool historyTool;
    private AiAgentToolContext ctx;

    @BeforeEach
    void setUp() {
        resultTool = new PerfMyResultTool(resultService, materialBuilder);
        historyTool = new PerfMyResultHistoryTool(resultService);
        FarmUserContext user = new FarmUserContext();
        user.setLoginname("alice");
        ctx = new AiAgentToolContext(user, null);
    }

    @Test
    void noLogin_rejectsBeforeQuery() {
        AiAgentToolContext anonymous = new AiAgentToolContext(null, null);
        String out = resultTool.execute("{}", anonymous);
        assertTrue(out.contains("需要登录"));
        verify(resultService, never()).mine(anyString(), anyString());
        verify(resultService, never()).history(anyString());
    }

    @Test
    void noHistory_returnsEmptyState() {
        when(resultService.history("alice")).thenReturn(new PerfMineHistoryView());
        String out = resultTool.execute("{}", ctx);
        assertTrue(out.contains("暂未查询到"));
    }

    @Test
    void latestArchived_usesHistorySummary_andNeverCallsMine() {
        PerfMineHistoryPoint point = point("c-old", "2025年度", "20250101", "20251231", true);
        point.setTotalscore(new BigDecimal("88"));
        point.setGradeName("A");
        when(resultService.history("alice")).thenReturn(history(point));

        String out = resultTool.execute("{}", ctx);

        assertTrue(out.contains("2025年度"));
        assertTrue(out.contains("已归档"));
        assertTrue(out.contains("88"));
        verify(resultService, never()).mine(anyString(), anyString());
    }

    @Test
    void mineThrowsBusinessException_returnsSafeTextWithoutInternalMessage() {
        when(resultService.mine("c1", "alice")).thenThrow(new RuntimeException("SQL_SECRET_TABLE_X"));
        String out = resultTool.execute("{\"cycleId\":\"c1\"}", ctx);
        assertTrue(out.contains("不可查看"));
        assertFalse(out.contains("SQL_SECRET"));
    }

    @Test
    void currentResult_rendersSummaryAndIndicatorFacts() {
        PerfMineResultView view = new PerfMineResultView();
        view.setCycleName("2026 上半年");
        view.setCstate("7");
        view.setBeginDate("20260101");
        view.setEndDate("20260630");
        view.setTotalscore(new BigDecimal("90.5000"));
        view.setGradeName("S");
        view.setRankNo(3L);
        view.setRosterSize(50);
        when(resultService.mine("c1", "alice")).thenReturn(view);
        when(materialBuilder.buildIndicatorFacts(view)).thenReturn("### 指标组最终得分\n- 业绩：27 分");

        String out = resultTool.execute("{\"cycleId\":\"c1\"}", ctx);

        assertTrue(out.contains("90.5"));
        assertTrue(out.contains("S"));
        assertTrue(out.contains("3/50"));
        assertTrue(out.contains("业绩：27 分"));
        assertTrue(out.contains("不含评价人票行"));
    }

    @Test
    void history_sortsByPeriodDesc_andDoesNotInventRankDenominator() {
        PerfMineHistoryPoint old = point("c1", "上期", "20250101", "20250630", false);
        old.setRankNo(5L);
        PerfMineHistoryPoint recent = point("c2", "本期", "20260101", "20260630", false);
        recent.setRankNo(2L);
        when(resultService.history("alice")).thenReturn(history(old, recent));

        String out = historyTool.execute("{}", ctx);

        assertTrue(out.indexOf("本期") < out.indexOf("上期"));
        assertTrue(out.contains("历史点不含段内人数"));
        assertFalse(out.contains("2/"));
    }

    private static PerfMineHistoryView history(PerfMineHistoryPoint... points) {
        PerfMineHistoryView view = new PerfMineHistoryView();
        view.setPoints(List.of(points));
        return view;
    }

    private static PerfMineHistoryPoint point(String cycleId, String name, String begin, String end,
                                              boolean archived) {
        PerfMineHistoryPoint p = new PerfMineHistoryPoint();
        p.setCycleId(cycleId);
        p.setCycleName(name);
        p.setBeginDate(begin);
        p.setEndDate(end);
        p.setArchived(archived);
        return p;
    }
}
