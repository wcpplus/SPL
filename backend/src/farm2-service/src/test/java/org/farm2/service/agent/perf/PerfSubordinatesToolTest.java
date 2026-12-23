package org.farm2.service.agent.perf;

import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.dto.cycle.PortalPublishedCyclePoint;
import org.farm2.perf.service.PerfCycleServiceInter;
import org.farm2.perf.service.PerfPortalStatsServiceInter;
import org.farm2.perf.service.PerfSheetServiceInter;
import org.farm2.perf.service.impl.ConfSnapshotParser;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 下属工具：cycleId 硬前置、归档零查询、汇报线过滤、仅 6/7 出分、147 全员、boolean 入参。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfSubordinatesToolTest {

    @Mock
    private PerfAgentPermissionService permissionService;
    @Mock
    private PerfCycleDao cycleDao;
    @Mock
    private PerfSheetServiceInter sheetService;
    @Mock
    private PerfPortalStatsServiceInter portalStatsService;
    @Mock
    private PerfCycleServiceInter cycleService;
    @Mock
    private ConfSnapshotParser snapshotParser;
    @Mock
    private DataResult dataResult;

    private PerfSubordinatesTool tool;
    private AiAgentToolContext ctx;

    @BeforeEach
    void setUp() {
        tool = new PerfSubordinatesTool(permissionService, cycleDao, sheetService,
                portalStatsService, cycleService, snapshotParser);
        FarmUserContext user = new FarmUserContext();
        user.setLoginname("mgr");
        ctx = new AiAgentToolContext(user, null);
        when(permissionService.resolveCached(ctx))
                .thenReturn(new PerfAgentPermissionService.PerfScope(false, "mgr"));
        when(permissionService.subordinateKeys(eq(ctx), eq("mgr"), anyBoolean()))
                .thenReturn(Set.of("bob"));
    }

    @Test
    void cycleNotFound_neverQueriesSheets() {
        when(cycleDao.findById("missing")).thenReturn(null);
        String out = tool.execute("{\"cycleId\":\"missing\"}", ctx);
        assertTrue(out.contains("未找到可查询的考核周期"));
        verify(sheetService, never()).searchSheet(any());
    }

    @Test
    void archivedCycle_neverQueriesSheets() {
        when(cycleDao.findById("c1")).thenReturn(cycle("c1", "1", "1", "7"));
        String out = tool.execute("{\"cycleId\":\"c1\"}", ctx);
        assertTrue(out.contains("已归档"));
        verify(sheetService, never()).searchSheet(any());
    }

    @Test
    void evaluatingCycle_filtersOutsiderAndHidesScoreColumns() {
        when(cycleDao.findById("c1")).thenReturn(cycle("c1", "0", "1", "4"));
        when(sheetService.searchSheet(any())).thenReturn(dataResult);
        when(dataResult.getData()).thenReturn(List.of(
                row("mgr", "经理", "3"),
                row("bob", "鲍勃", "3"),
                row("charlie", "外人", "3")));

        String out = tool.execute("{\"cycleId\":\"c1\"}", ctx);

        assertTrue(out.contains("鲍勃"));
        assertTrue(out.contains("经理"));
        assertFalse(out.contains("外人"));
        assertFalse(out.contains("总分 "));
        assertTrue(out.contains("未到公示/发布阶段"));
    }

    @Test
    void publishedCycle_showsScoreGradeAndRank() {
        PerfCycle cycle = cycle("c1", "0", "1", "7");
        when(cycleDao.findById("c1")).thenReturn(cycle);
        when(sheetService.searchSheet(any())).thenReturn(dataResult);
        Map<String, Object> bob = row("bob", "鲍勃", "8");
        bob.put("TOTALSCORE", 88.5);
        bob.put("GRADE", "A");
        bob.put("RANKNO", 2);
        when(dataResult.getData()).thenReturn(List.of(bob));
        when(snapshotParser.parse(cycle)).thenThrow(new RuntimeException("bad snapshot"));

        String out = tool.execute("{\"cycleId\":\"c1\"}", ctx);

        assertTrue(out.contains("总分 88.5"));
        assertTrue(out.contains("等次 A"));
        assertTrue(out.contains("段内排名 2"));
        assertTrue(out.contains("分母未返回"));
    }

    @Test
    void analysisPermission_seesEveryone_andDoesNotResolveSubordinates() {
        when(permissionService.resolveCached(ctx))
                .thenReturn(new PerfAgentPermissionService.PerfScope(true, "mgr"));
        when(cycleDao.findById("c1")).thenReturn(cycle("c1", "0", "1", "7"));
        when(sheetService.searchSheet(any())).thenReturn(dataResult);
        when(dataResult.getData()).thenReturn(List.of(row("charlie", "外人", "8")));

        String out = tool.execute("{\"cycleId\":\"c1\"}", ctx);

        assertTrue(out.contains("外人"));
        verify(permissionService, never()).subordinateKeys(any(), anyString(), anyBoolean());
    }

    @Test
    void defaultCycle_usesLatestPublished() {
        PortalPublishedCyclePoint point = new PortalPublishedCyclePoint();
        point.setCycleId("c9");
        when(portalStatsService.loadPublishedCycles(anyInt())).thenReturn(List.of(point));
        when(cycleDao.findById("c9")).thenReturn(cycle("c9", "0", "1", "7"));
        when(sheetService.searchSheet(any())).thenReturn(dataResult);
        when(dataResult.getData()).thenReturn(List.of());

        String out = tool.execute("{}", ctx);

        verify(portalStatsService).loadPublishedCycles(1);
        verify(cycleDao).findById("c9");
        assertTrue(out.contains("没有您可见的考核对象"));
    }

    @Test
    void directOnlyBoolean_isParsed_notDropped() {
        when(cycleDao.findById("c1")).thenReturn(cycle("c1", "0", "1", "4"));
        when(sheetService.searchSheet(any())).thenReturn(dataResult);
        when(dataResult.getData()).thenReturn(List.of());

        tool.execute("{\"cycleId\":\"c1\",\"directOnly\":true}", ctx);

        verify(permissionService).subordinateKeys(ctx, "mgr", true);
    }

    @Test
    void noSubordinates_onlySelfVisible() {
        when(permissionService.subordinateKeys(eq(ctx), eq("mgr"), anyBoolean())).thenReturn(Set.of());
        when(cycleDao.findById("c1")).thenReturn(cycle("c1", "0", "1", "4"));
        when(sheetService.searchSheet(any())).thenReturn(dataResult);
        when(dataResult.getData()).thenReturn(List.of(row("bob", "鲍勃", "3")));

        String out = tool.execute("{\"cycleId\":\"c1\"}", ctx);
        assertFalse(out.contains("鲍勃"));
        assertTrue(out.contains("仅本人"));
    }

    private static PerfCycle cycle(String id, String archived, String state, String cstate) {
        PerfCycle cycle = new PerfCycle();
        cycle.setId(id);
        cycle.setName("2026 上半年考核");
        cycle.setArchstate(archived);
        cycle.setState(state);
        cycle.setCstate(cstate);
        cycle.setBegindate("20260101");
        cycle.setEnddate("20260630");
        return cycle;
    }

    private static Map<String, Object> row(String key, String name, String sstate) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("OBJKEY", key);
        row.put("OBJNAME", name);
        row.put("ORGNAME", "研发中心");
        row.put("POSTNAME", "工程师");
        row.put("SSTATE", sstate);
        row.put("EXEMPTTYPE", "0");
        return row;
    }
}
