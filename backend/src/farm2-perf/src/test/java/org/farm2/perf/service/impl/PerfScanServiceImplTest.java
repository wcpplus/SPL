package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.event.PerfEventEmitter;
import org.farm2.perf.service.PerfCycleServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atMostOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F5 扫描内核四车道单测（D-76~D-78、D-81）。
 * 时间以入参下传（scanCycleLanesAt），不起真定时器；SQL 谓词本身归真机冒烟清单。
 * 重点锁：车道顺序、单行异常隔离、确认兜底只调安全语句、催办认领防重与项目缓存、自然日阈值边界。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfScanServiceImplTest {

    private static final String NOW = "20261119120000";

    @Mock
    private PerfCycleWindowMapper windowMapper;
    @Mock
    private PerfCycleMapper cycleMapper;
    @Mock
    private PerfEtaskMapper etaskMapper;
    @Mock
    private PerfCycleDao cycleDao;
    @Mock
    private PerfProjectDao projectDao;
    @Mock
    private PerfCycleServiceInter cycleService;
    @Mock
    private PerfSheetDao sheetDao;
    @Mock
    private PerfGroupDao groupDao;
    @Mock
    private PerfEunitDao eunitDao;
    @Mock
    private PerfEventEmitter eventEmitter;
    //P8-2：确认兜底 2→3 收口器（字段注入，手工塞 mock）
    @Mock
    private PerfCycleStageAdvancer stageAdvancer;

    private PerfScanServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PerfScanServiceImpl(windowMapper, cycleMapper, etaskMapper,
                cycleDao, projectDao, cycleService, sheetDao, groupDao, eunitDao, eventEmitter);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "stageAdvancer", stageAdvancer);
        //名称富化默认桩：窗口夹具固定 g1/u1，批量查返回名称；具体用例可覆盖
        org.farm2.perf.domain.PerfGroup g1 = new org.farm2.perf.domain.PerfGroup();
        g1.setId("g1");
        g1.setName("评价组1");
        org.farm2.perf.domain.PerfEunit u1 = new org.farm2.perf.domain.PerfEunit();
        u1.setId("u1");
        u1.setName("评价单元1");
        lenient().when(groupDao.findByIds(anyList())).thenReturn(List.of(g1));
        lenient().when(eunitDao.findByIds(anyList())).thenReturn(List.of(u1));
        lenient().when(sheetDao.listByCycle(anyString())).thenReturn(List.of());
    }

    /*--------------------------------- 车道骨架 ---------------------------------*/

    @Test
    void scan_runsFourLanesInFixedOrder() {
        service.scanCycleLanesAt(NOW);

        InOrder order = inOrder(cycleMapper, windowMapper);
        order.verify(cycleMapper).listConfirmPendingCycles();
        order.verify(windowMapper).findDueOpen(anyString());
        order.verify(windowMapper).findDueClose(anyString());
        order.verify(windowMapper).listOpenForWarn();
    }

    @Test
    void scan_emptyCandidates_completesWithoutError() {
        service.scanCycleLanesAt(NOW);
        verify(cycleService, never()).openWindow(anyString(), anyString());
        verify(cycleService, never()).closeWindow(anyString(), anyString());
    }

    /*--------------------------------- 车道①确认兜底（D-81） ---------------------------------*/

    @Test
    void confirmFallback_callsSafeAdvancePerCycle_andNeverForce() {
        PerfCycle c1 = cycle("c1", "p1");
        PerfCycle c2 = cycle("c2", "p1");
        when(cycleMapper.listConfirmPendingCycles()).thenReturn(List.of(c1, c2));

        service.scanCycleLanesAt(NOW);

        //P8-2：安全推进收口到 stageAdvancer，逐周期调用、绝不走 force
        verify(stageAdvancer).tryEnterExecutionByAllConfirmed("c1", NOW);
        verify(stageAdvancer).tryEnterExecutionByAllConfirmed("c2", NOW);
        verify(stageAdvancer, never()).forceEnterExecution(anyString(), anyString(), anyString());
        //本服务不注入 PerfConfirmService，force 系列在编译期即不可达；行为上开窗车道也不应被确认车道触发
        verify(cycleService, never()).openWindow(anyString(), anyString());
    }

    @Test
    void confirmFallback_singleFailure_doesNotStopRemainingCycles() {
        PerfCycle c1 = cycle("c1", "p1");
        PerfCycle c2 = cycle("c2", "p1");
        when(cycleMapper.listConfirmPendingCycles()).thenReturn(List.of(c1, c2));
        //P8-2：收口器对 c1 抛异常，验证单行失败不连坐 c2
        org.mockito.Mockito.doThrow(new RuntimeException("模拟 DB 抖动")).when(stageAdvancer)
                .tryEnterExecutionByAllConfirmed(eq("c1"), anyString());

        service.scanCycleLanesAt(NOW);

        verify(stageAdvancer).tryEnterExecutionByAllConfirmed("c2", NOW);
    }

    @Test
    void confirmFallback_queryThrows_laterLanesStillRun() {
        when(cycleMapper.listConfirmPendingCycles()).thenThrow(new RuntimeException("查询失败"));

        service.scanCycleLanesAt(NOW);

        verify(windowMapper).findDueOpen(anyString());
        verify(windowMapper).findDueClose(anyString());
        verify(windowMapper).listOpenForWarn();
    }

    /*--------------------------------- 车道②到点开窗 ---------------------------------*/

    @Test
    void dueOpen_invokesOpenWindowPerRow_andIsolatesFailure() {
        PerfCycleWindow w1 = window("c1", "u1", "20261120235959");
        PerfCycleWindow w2 = window("c1", "u2", "20261120235959");
        when(windowMapper.findDueOpen(NOW)).thenReturn(List.of(w1, w2));
        doThrow(new RuntimeException("开窗失败")).when(cycleService).openWindow("c1", "u1");

        service.scanCycleLanesAt(NOW);

        verify(cycleService).openWindow("c1", "u1");
        verify(cycleService).openWindow("c1", "u2");
    }

    /*--------------------------------- 车道③到点关窗 ---------------------------------*/

    @Test
    void dueClose_invokesCloseWindowPerRow() {
        PerfCycleWindow w1 = window("c1", "u1", "20261118235959");
        when(windowMapper.findDueClose(NOW)).thenReturn(List.of(w1));

        service.scanCycleLanesAt(NOW);

        verify(cycleService).closeWindow("c1", "u1");
    }

    @Test
    void dueClose_queryThrows_doesNotPropagate() {
        when(windowMapper.findDueClose(anyString())).thenThrow(new RuntimeException("查询失败"));

        service.scanCycleLanesAt(NOW);

        verify(cycleService, never()).closeWindow(anyString(), anyString());
        verify(windowMapper).listOpenForWarn();
    }

    /*--------------------------------- 车道④催办（D-78） ---------------------------------*/

    @Test
    void warn_projectUnconfigured_skipsEntirely() {
        when(windowMapper.listOpenForWarn()).thenReturn(List.of(window("c1", "u1", "20261120235959")));
        when(cycleDao.findById("c1")).thenReturn(cycle("c1", "p1"));
        when(projectDao.findById("p1")).thenReturn(projectWithJson(null));

        service.scanCycleLanesAt(NOW);

        verify(etaskMapper, never()).claimWarned(anyString(), anyString(), anyString());
    }

    @Test
    void warn_zeroDays_skips() {
        when(windowMapper.listOpenForWarn()).thenReturn(List.of(window("c1", "u1", "20261120235959")));
        when(cycleDao.findById("c1")).thenReturn(cycle("c1", "p1"));
        when(projectDao.findById("p1")).thenReturn(projectWithJson("{\"windowRemindDays\":0}"));

        service.scanCycleLanesAt(NOW);

        verify(etaskMapper, never()).findWarnCandidates(anyString(), anyString());
    }

    @Test
    void warn_brokenJson_toleratedAndSkipped() {
        when(windowMapper.listOpenForWarn()).thenReturn(List.of(window("c1", "u1", "20261120235959")));
        when(cycleDao.findById("c1")).thenReturn(cycle("c1", "p1"));
        when(projectDao.findById("p1")).thenReturn(projectWithJson("坏JSON"));

        service.scanCycleLanesAt(NOW);

        verify(etaskMapper, never()).claimWarned(anyString(), anyString(), anyString());
    }

    @Test
    void warn_beforeRemindBand_doesNotQueryCandidates() {
        //窗止 20261120，N=2 → 催办带起点 20261118 000000；NOW=20261117 尚在带外
        when(windowMapper.listOpenForWarn()).thenReturn(List.of(window("c1", "u1", "20261120235959")));
        when(cycleDao.findById("c1")).thenReturn(cycle("c1", "p1"));
        when(projectDao.findById("p1")).thenReturn(projectWithJson("{\"windowRemindDays\":2}"));

        service.scanCycleLanesAt("20261117120000");

        verify(etaskMapper, never()).findWarnCandidates(anyString(), anyString());
    }

    @Test
    void warn_withinBand_claimsEachCandidate_andSkipsLostClaim() {
        when(windowMapper.listOpenForWarn()).thenReturn(List.of(window("c1", "u1", "20261120235959")));
        when(cycleDao.findById("c1")).thenReturn(cycle("c1", "p1"));
        when(projectDao.findById("p1")).thenReturn(projectWithJson("{\"windowRemindDays\":2}"));
        PerfEtask t1 = etask("t1", "user001");
        t1.setSheetid("s1");
        PerfEtask t2 = etask("t2", "user002");
        t2.setSheetid("s2");
        when(etaskMapper.findWarnCandidates("c1", "u1")).thenReturn(List.of(t1, t2));
        when(etaskMapper.claimWarned(anyString(), anyString(), anyString())).thenReturn(1, 0);
        PerfSheet sheet1 = new PerfSheet();
        sheet1.setId("s1");
        sheet1.setObjname("张三");
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet1));

        service.scanCycleLanesAt(NOW);

        //两票都尝试认领；第二票被别的实例抢发（返 0）不报错且不计入名单
        verify(etaskMapper).claimWarned(eq("t1"), anyString(), anyString());
        verify(etaskMapper).claimWarned(eq("t2"), anyString(), anyString());
        //P8-3：只有认领成功的 t1 评价人进聚合名单，全窗口 1 条 WARN；非共评 shared=false
        verify(eventEmitter, times(1)).emitTaskWarn(any(), eq("评价组1"), eq("评价单元1"),
                eq("20261120235959"), eq(List.of("user001")), eq(false));
    }

    @Test
    void warn_sharedGroup_emitsWithSharedFlagForFillCopy() {
        //F7-S3 刀6：共评组（GROUPTYPE=4）催办事件带 shared=true，文案分流在 Emitter 落地
        when(windowMapper.listOpenForWarn()).thenReturn(List.of(window("c1", "u1", "20261120235959")));
        when(cycleDao.findById("c1")).thenReturn(cycle("c1", "p1"));
        when(projectDao.findById("p1")).thenReturn(projectWithJson("{\"windowRemindDays\":2}"));
        org.farm2.perf.domain.PerfGroup sharedGroup = new org.farm2.perf.domain.PerfGroup();
        sharedGroup.setId("g1");
        sharedGroup.setName("民主测评共评组");
        sharedGroup.setGrouptype("4");
        when(groupDao.findByIds(anyList())).thenReturn(List.of(sharedGroup));
        PerfEtask t1 = etask("t1", "user001");
        t1.setSheetid("s1");
        when(etaskMapper.findWarnCandidates("c1", "u1")).thenReturn(List.of(t1));
        when(etaskMapper.claimWarned(anyString(), anyString(), anyString())).thenReturn(1);

        service.scanCycleLanesAt(NOW);

        verify(eventEmitter).emitTaskWarn(any(), eq("民主测评共评组"), eq("评价单元1"),
                eq("20261120235959"), eq(List.of("user001")), eq(true));
        //组实体只一轮 IN 批量查，名称与组型同源零 N+1
        verify(groupDao, times(1)).findByIds(anyList());
    }

    @Test
    void warn_singleCandidate_aggregatesOneEvent() {
        when(windowMapper.listOpenForWarn()).thenReturn(List.of(window("c1", "u1", "20261120235959")));
        when(cycleDao.findById("c1")).thenReturn(cycle("c1", "p1"));
        when(projectDao.findById("p1")).thenReturn(projectWithJson("{\"windowRemindDays\":2}"));
        PerfEtask t1 = etask("t1", "user001");
        t1.setSheetid("s-missing");
        when(etaskMapper.findWarnCandidates("c1", "u1")).thenReturn(List.of(t1));
        when(etaskMapper.claimWarned(anyString(), anyString(), anyString())).thenReturn(1);

        service.scanCycleLanesAt(NOW);

        //P8-3：聚合事件不再依赖被考核人姓名，单候选照常发 1 条，名单即评价人键
        verify(eventEmitter).emitTaskWarn(any(), eq("评价组1"), eq("评价单元1"),
                eq("20261120235959"), eq(List.of("user001")), eq(false));
    }

    @Test
    void warn_sameProjectAcrossWindows_loadsProjectOnce() {
        //同周期两窗口 + 同项目，cycle/project 走本地缓存防 N+1
        when(windowMapper.listOpenForWarn()).thenReturn(List.of(
                window("c1", "u1", "20261120235959"),
                window("c1", "u2", "20261120235959")));
        when(cycleDao.findById("c1")).thenReturn(cycle("c1", "p1"));
        when(projectDao.findById("p1")).thenReturn(projectWithJson("{\"windowRemindDays\":2}"));
        when(etaskMapper.findWarnCandidates(anyString(), anyString())).thenReturn(List.of());

        service.scanCycleLanesAt(NOW);

        verify(cycleDao, atMostOnce()).findById("c1");
        verify(projectDao, atMostOnce()).findById("p1");
    }

    /*--------------------------------- 自然日阈值边界 ---------------------------------*/

    @Test
    void warnThreshold_naturalDayBoundaries() {
        //N=1 常规
        assertEquals("20261119000000", PerfScanServiceImpl.warnThreshold("20261120235959", 1));
        //跨月：12月1日窗止，N=1 → 11月30日
        assertEquals("20261130000000", PerfScanServiceImpl.warnThreshold("20261201235959", 1));
        //跨年：2027年1月1日窗止，N=1 → 2026年12月31日
        assertEquals("20261231000000", PerfScanServiceImpl.warnThreshold("20270101235959", 1));
        //跨月 N=10：1月5日窗止 → 上年12月26日
        assertEquals("20251226000000", PerfScanServiceImpl.warnThreshold("20260105235959", 10));
        //N=1 窗止 11-20 → 阈值 11-19 00:00:00：11-19 当天 23:59 已在带内，11-18 23:59 仍在带外
        String threshold = PerfScanServiceImpl.warnThreshold("20261120235959", 1);
        assertEquals("20261119000000", threshold);
        assertTrue("20261119235959".compareTo(threshold) >= 0);
        assertTrue("20261118235959".compareTo(threshold) < 0);
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfCycle cycle(String id, String projectId) {
        PerfCycle c = new PerfCycle();
        c.setId(id);
        c.setProjectid(projectId);
        return c;
    }

    private PerfCycleWindow window(String cycleId, String unitId, String winEnd) {
        PerfCycleWindow w = new PerfCycleWindow();
        w.setCycleid(cycleId);
        w.setUnitid(unitId);
        w.setGroupid("g1");
        w.setWinend(winEnd);
        return w;
    }

    private PerfProject projectWithJson(String warnjson) {
        PerfProject p = new PerfProject();
        p.setId("p1");
        p.setWarnjson(warnjson);
        return p;
    }

    private PerfEtask etask(String id, String raterKey) {
        PerfEtask t = new PerfEtask();
        t.setId(id);
        t.setRaterkey(raterKey);
        return t;
    }
}
