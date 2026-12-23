package org.farm2.perf.service.impl;

import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.perf.dao.PerfCheckinMapper;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfKeyeventMapper;
import org.farm2.perf.dao.PerfRaterListMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfSharedServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F3-4 M2 考核表手动再关闭（POST /api/perfsheet/{id}/reclose，点码 090）单测：
 * 双终态闸、表态预校、清标记→原子推进顺序、NOT IN 待评返 0 点名、TASK_CLOSE（objtype=SHEET）审计。
 * 原子 NOT IN 子查询的 SQL 谓词语义归真机冒烟清单（Mockito 验不了）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfSheetRecloseTest {

    private static final String SHEET = "sheet1";
    private static final String CYCLE = "cyc1";
    private static final String ADMIN = "admin001";

    @Mock PerfSheetDao perfSheetDao;
    @Mock PerfSheetMapper perfSheetMapper;
    @Mock PerfCycleDao perfCycleDao;
    @Mock PerfCycleWindowMapper perfCycleWindowMapper;
    @Mock PerfRaterListMapper perfRaterListMapper;
    @Mock PerfResolveFailMapper perfResolveFailMapper;
    @Mock PerfEtaskMapper perfEtaskMapper;
    @Mock PerfDynitemMapper perfDynitemMapper;
    @Mock PerfCheckinMapper perfCheckinMapper;
    @Mock PerfKeyeventMapper perfKeyeventMapper;
    @Mock PerfScoreMapper perfScoreMapper;
    @Mock PerfScopeResolver scopeResolver;
    @Mock PerfCyclePlanner planner;
    @Mock PerfRuntimeWriter runtimeWriter;
    @Mock PerfAuditServiceInter perfAuditService;
    @Mock DicEntityServiceInter dicEntityService;
    @Mock DicTypeServiceInter dicTypeService;
    @Mock PerfEtaskReconcileService etaskReconcileService;
    @Mock PerfSharedServiceInter sharedService;

    private PerfSheetServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PerfSheetServiceImpl(perfSheetDao, perfSheetMapper, perfCycleDao, perfCycleWindowMapper,
                perfRaterListMapper, perfResolveFailMapper, perfEtaskMapper, perfDynitemMapper,
                perfCheckinMapper, perfKeyeventMapper, perfScoreMapper, scopeResolver, planner,
                runtimeWriter, perfAuditService, dicEntityService, dicTypeService, etaskReconcileService,
                sharedService);
        lenient().when(perfSheetDao.findById(SHEET)).thenReturn(sheet("4"));
        lenient().when(perfCycleDao.findById(CYCLE)).thenReturn(cycle("4"));
        lenient().when(perfCycleDao.lockById(anyString()))
                .thenAnswer(inv -> perfCycleDao.findById(inv.getArgument(0)));
        //原子推进默认成功（0 行拦截路径单独覆写）；清标记默认 0 行合法
        lenient().when(perfSheetMapper.closeToCalibrationAtomic(anyString(), anyString(), anyString()))
                .thenReturn(1);
    }

    @Test
    void reclose_blankLoginOrId_rejected() {
        assertThrows(RuntimeException.class, () -> service.reclose(SHEET, " "));
        assertThrows(RuntimeException.class, () -> service.reclose("  ", ADMIN));
        verify(perfSheetMapper, never()).closeToCalibrationAtomic(anyString(), anyString(), anyString());
    }

    @Test
    void reclose_missingOrDeletedSheet_rejected() {
        when(perfSheetDao.findById(SHEET)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.reclose(SHEET, ADMIN));
        PerfSheet deleted = sheet("4");
        deleted.setState("9");
        when(perfSheetDao.findById(SHEET)).thenReturn(deleted);
        assertThrows(RuntimeException.class, () -> service.reclose(SHEET, ADMIN));
        verify(perfSheetMapper, never()).closeToCalibrationAtomic(anyString(), anyString(), anyString());
    }

    @Test
    void reclose_sheetNotInEvalInProgress_namedByCurrentState() {
        when(perfSheetDao.findById(SHEET)).thenReturn(sheet("5"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reclose(SHEET, ADMIN));
        assertTrue(ex.getMessage().contains("仅评价中"));
        verify(perfEtaskMapper, never()).clearReopenFlagsBySheet(anyString(), anyString(), anyString());
        verify(perfSheetMapper, never()).closeToCalibrationAtomic(anyString(), anyString(), anyString());
    }

    @Test
    void reclose_forceStoppedCycle_rejected() {
        when(perfCycleDao.findById(CYCLE)).thenReturn(cycle("8"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reclose(SHEET, ADMIN));
        assertTrue(ex.getMessage().contains("仅评价中"));
        verify(perfSheetMapper, never()).closeToCalibrationAtomic(anyString(), anyString(), anyString());
    }

    @Test
    void reclose_publishedCycle_rejected() {
        when(perfCycleDao.findById(CYCLE)).thenReturn(cycle("7"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reclose(SHEET, ADMIN));
        assertTrue(ex.getMessage().contains("仅评价中"));
        verify(perfSheetMapper, never()).closeToCalibrationAtomic(anyString(), anyString(), anyString());
    }

    @Test
    void reclose_happy_clearsFlagsBeforeAtomicCloseAndAuditsSheet() {
        service.reclose(SHEET, ADMIN);

        //D-34：先清同表重开标记残留，再原子推进 4→5
        InOrder inOrder = inOrder(perfEtaskMapper, perfSheetMapper);
        inOrder.verify(perfEtaskMapper).clearReopenFlagsBySheet(eq(SHEET), anyString(), eq(ADMIN));
        inOrder.verify(perfSheetMapper).closeToCalibrationAtomic(eq(SHEET), anyString(), eq(ADMIN));
        //F7-S3 刀5a：原子推进成功后补共评定格（无共评行时门面内部零操作），失败路径不触发
        verify(sharedService).freezeOnSheetReclose(eq(SHEET), eq(CYCLE), any());
        //TASK_CLOSE 双 objtype：本处 SHEET
        verify(perfAuditService).append(eq("SHEET"), eq(SHEET), eq("TASK_CLOSE"), any(), any(), any());
    }

    @Test
    void reclose_pendingTasks_atomicReturnsZero_namedErrorNoAudit() {
        when(perfSheetMapper.closeToCalibrationAtomic(anyString(), anyString(), anyString())).thenReturn(0);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reclose(SHEET, ADMIN));
        assertTrue(ex.getMessage().contains("待评价任务"));
        //标记已清但推进失败，整笔事务回滚（测试内无事务环境，验证不发审计即可）
        verify(perfAuditService, never()).append(anyString(), anyString(), anyString(),
                any(), any(), any());
        //F7-S3 刀5a：推进未成功不得触发共评定格
        verify(sharedService, never()).freezeOnSheetReclose(anyString(), anyString(), any());
    }

    @Test
    void reclose_missingCycle_rejected() {
        when(perfCycleDao.findById(CYCLE)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.reclose(SHEET, ADMIN));
        verify(perfSheetMapper, never()).closeToCalibrationAtomic(anyString(), anyString(), anyString());
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfSheet sheet(String sstate) {
        PerfSheet s = new PerfSheet();
        s.setId(SHEET);
        s.setState("1");
        s.setCycleid(CYCLE);
        s.setSstate(sstate);
        return s;
    }

    private PerfCycle cycle(String cstate) {
        PerfCycle c = new PerfCycle();
        c.setState("1");
        c.setCstate(cstate);
        return c;
    }
}
