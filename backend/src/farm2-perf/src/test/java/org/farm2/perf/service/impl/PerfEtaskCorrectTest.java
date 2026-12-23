package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleWindowDao;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskDao;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfEtaskServiceInter;
import org.farm2.perf.service.PerfSharedServiceInter;
import org.farm2.perf.domain.PerfGroup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F3-4 管理员任务纠错三件套单测（点码 090）：统一重开/任务改派/人工关闭。
 * 锁行为、条件认领 0 行、D-62 兄弟守卫、撞键预检与 DuplicateKey 兜底、CLOSESOURCE 双轨、
 * 可选原因归一、afterCommit 重算注册全在本类锁行为；SQL 文本与 NOT EXISTS/原子谓词归真机冒烟清单。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfEtaskCorrectTest {

    private static final String LOGIN = "user001";
    private static final String ADMIN = "admin001";
    private static final String NEW_RATER = "user002";
    private static final String NEW_NAME = "赵六";
    private static final String ETASK = "etask1";
    private static final String SHEET = "sheet1";
    private static final String CYCLE = "cyc1";
    private static final String UNIT = "u1";
    private static final String GROUP = "g1";

    @Mock private PerfEtaskDao etaskDao;
    @Mock private PerfSheetDao sheetDao;
    @Mock private PerfCycleDao cycleDao;
    @Mock private PerfCycleWindowDao windowDao;
    @Mock private PerfCycleWindowMapper windowMapper;
    @Mock private PerfScoreMapper scoreMapper;
    @Mock private PerfDynitemMapper dynitemMapper;
    @Mock private PerfEtaskMapper etaskMapper;
    @Mock private PerfSheetMapper sheetMapper;
    @Mock private CycleSchemeAssembler schemeAssembler;
    @Mock private SchemeSnapshotLoader schemeSnapshotLoader;
    @Mock private PrereqGuard prereqGuard;
    @Mock private TicketValueValidator valueValidator;
    @Mock private PerfDraftWriter draftWriter;
    @Mock private PerfAuditServiceInter auditService;
    @Mock private PerfRecalcService recalcService;
    @Mock private SchemeViewAssembler schemeViewAssembler;
    @Mock private org.farm2.perf.dao.PerfEunitDao eunitDao;
    @Mock private org.farm2.perf.dao.PerfGroupDao groupDao;
    @Mock private org.farm2.perf.dao.PerfResolveFailMapper resolveFailMapper;
    @Mock private org.farm2.perf.dao.PerfScopeMapper scopeMapper;
    @Mock private PerfEtaskFactory etaskFactory;
    @Mock private PerfRuntimeWriter runtimeWriter;
    @Mock private PerfAttachmentService attachmentService;
    @Mock private PerfSharedServiceInter sharedService;
    //P8-3：纠错重开补派事件（字段注入，手工塞 mock）
    @Mock private org.farm2.perf.event.PerfEventEmitter eventEmitter;

    private PerfEtaskServiceInter service;

    @BeforeEach
    void setUp() {
        service = new PerfEtaskServiceImpl(etaskDao, sheetDao, cycleDao, windowDao, windowMapper,
                scoreMapper, dynitemMapper, etaskMapper, sheetMapper,
                schemeAssembler, schemeSnapshotLoader, prereqGuard, valueValidator,
                draftWriter, auditService, recalcService, schemeViewAssembler, eunitDao, groupDao,
                resolveFailMapper, scopeMapper, etaskFactory, runtimeWriter, attachmentService,
                sharedService);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "eventEmitter", eventEmitter);

        lenient().when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "4"));
        lenient().when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN, "4"));
        lenient().when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("2"));
        //独立审查 M1：共评重开走窗口行 FOR UPDATE 前置锁（W→E），默认开窗态；特殊态用例单独覆写
        lenient().when(windowMapper.lockByUnit(CYCLE, UNIT)).thenReturn(window("2"));
        //默认活动周期（state=1、非 7/8 终态）；终态拒绝用例单独覆写
        lenient().when(cycleDao.findById(CYCLE)).thenReturn(cycle("4"));
        //所有纠错动作统一周期行锁，终态用例通过 findById 覆写后同步生效
        lenient().when(cycleDao.lockById(anyString()))
                .thenAnswer(inv -> cycleDao.findById(inv.getArgument(0)));
        lenient().when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(new Scheme());
        //账号闸默认放行（停用/接口账号场景单独覆写为空集）
        lenient().when(scopeMapper.filterEnabledLoginnames(anyList()))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(etaskFactory.loadNameMap(Set.of(NEW_RATER)))
                .thenReturn(Map.of(NEW_RATER, NEW_NAME));
        //撞键预检/兄弟守卫默认无冲突
        lenient().when(etaskMapper.existsByBizKey(anyString(), anyString(), anyString())).thenReturn(0);
        lenient().when(etaskMapper.countSiblingTasks(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(0);
        //三条条件认领默认成功（0 行路径单独覆写）
        lenient().when(etaskMapper.claimReopen(anyString(), anyString(), anyString(), any())).thenReturn(1);
        lenient().when(etaskMapper.claimManualClose(anyString(), anyString(), anyString(), any())).thenReturn(1);
        lenient().when(etaskMapper.reassignRater(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(1);
        //人工关闭默认无附件值槽，草稿清理链路空转
        lenient().when(attachmentService.collectFileValueKeys(any())).thenReturn(Set.of());
        //返工翻转：默认无票无动态行（有票路径单独 stub）
        lenient().when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of());
        lenient().when(dynitemMapper.listIdsByOwner(anyString(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of());
    }

    /*--------------------------------- 统一重开 reopen ---------------------------------*/

    @Test
    void reopen_blankLogin_rejected() {
        assertThrows(RuntimeException.class, () -> service.reopen(ETASK, null, " ", null));
        verify(etaskMapper, never()).claimReopen(anyString(), anyString(), anyString(), any());
    }

    @Test
    void reopen_missingOrDeletedTask_rejected() {
        //M2 新流程：存在性在无锁预读（findById）阶段拦截，周期锁/任务锁都不拿
        when(etaskDao.findById(ETASK)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.reopen(ETASK, null, ADMIN, null));
        PerfEtask deleted = etask(LOGIN, "4");
        deleted.setState("9");
        when(etaskDao.findById(ETASK)).thenReturn(deleted);
        assertThrows(RuntimeException.class, () -> service.reopen(ETASK, null, ADMIN, null));
        verify(cycleDao, never()).lockById(anyString());
        verify(etaskMapper, never()).claimReopen(anyString(), anyString(), anyString(), any());
    }

    @Test
    void reopen_pendingTask_wrongStateRejected() {
        when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN, "1"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, null));
        assertTrue(ex.getMessage().contains("仅已提交或已关闭"));
        verify(cycleDao, never()).lockById(anyString());
        verify(etaskMapper, never()).claimReopen(anyString(), anyString(), anyString(), any());
    }

    @Test
    void reopen_fromClosed4_closedWindow_setsFlagWithoutFlippingDrafts() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "4"));
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("3"));

        service.reopen(ETASK, "  请补评  ", ADMIN, null);

        //补评：TSTATE 4→1 带特许标记，NOTE 落 trim 后原因，不触发票/动态行翻转
        verify(etaskMapper).claimReopen(eq(ETASK), anyString(), eq(ADMIN), eq("请补评"));
        verify(scoreMapper, never()).markDraft(anyString(), anyString(), anyString(), anyString());
        verify(dynitemMapper, never()).markDraft(anyList(), anyString(), anyString());
        verify(sheetMapper).revertToEvalInProgress(eq(SHEET), anyString(), eq(ADMIN));
        verify(auditService).append(eq("ETASK"), eq(ETASK), eq("TASK_REOPEN"), any(), any(), any());
        verify(recalcService).recalc(SHEET);
    }

    @Test
    void reopen_manualClosedTask_canBeRescuedByManualChannel() {
        //CLOSESOURCE 双轨：手动重开不带 CLOSESOURCE 谓词，人工关错了专用通道要能救回
        PerfEtask manualClosed = etask(LOGIN, "4");
        manualClosed.setClosesource("2");
        when(etaskDao.lockById(ETASK)).thenReturn(manualClosed);

        service.reopen(ETASK, null, ADMIN, null);

        verify(etaskMapper).claimReopen(eq(ETASK), anyString(), eq(ADMIN), isNull());
    }

    @Test
    void reopen_fromSubmitted2_flipsTicketAndDynRowsBackToDraft() {
        //M2 新流程：源态在无锁预读判定，findById/lockById 同给 2 态
        when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN, "2"));
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "2"));
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of(scoreRow("1")));
        when(scoreMapper.markDraft(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(dynitemMapper.listIdsByOwner(eq(CYCLE), eq(SHEET), eq(GROUP), eq(LOGIN), eq("2")))
                .thenReturn(List.of("d1", "d2"));
        when(dynitemMapper.markDraft(anyList(), anyString(), anyString())).thenReturn(2);

        service.reopen(ETASK, "请返工", ADMIN, null);

        verify(etaskMapper).claimReopen(eq(ETASK), anyString(), eq(ADMIN), eq("请返工"));
        verify(scoreMapper).markDraft(eq(SHEET), eq(UNIT), eq(LOGIN), anyString());
        verify(dynitemMapper).markDraft(eq(List.of("d1", "d2")), eq(LOGIN), anyString());
        verify(recalcService).recalc(SHEET);
        //P8-3：重开发补派事件，source=REOPEN，名单为单评价人；winEnd 夹具为 null 用 nullable
        verify(eventEmitter).emitWindowSupplement(any(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.nullable(String.class), anyList(),
                eq(org.farm2.perf.event.PerfEventEmitter.SOURCE_REOPEN));
    }

    @Test
    void reopen_blankReason_persistsNullToClearOldNote() {
        service.reopen(ETASK, "   ", ADMIN, null);
        //D-59：空白归一 null，语句显式清掉上一轮退票/关闭旧文本
        verify(etaskMapper).claimReopen(eq(ETASK), anyString(), eq(ADMIN), isNull());
    }

    @Test
    void reopen_reasonExactly512_acceptedAnd513_rejected() {
        service.reopen(ETASK, "x".repeat(512), ADMIN, null);
        verify(etaskMapper).claimReopen(eq(ETASK), anyString(), eq(ADMIN), anyString());

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, "x".repeat(513), ADMIN, null));
        assertTrue(ex.getMessage().contains("512"));
    }

    @Test
    void reopen_noWindowAndWaitingWindow_rejected() {
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.reopen(ETASK, null, ADMIN, null));

        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("1"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, null));
        assertTrue(ex.getMessage().contains("尚未开放"));
        verify(etaskMapper, never()).claimReopen(anyString(), anyString(), anyString(), any());
    }

    @Test
    void reopen_claimReturnsZero_noAuditNoRecalc() {
        when(etaskMapper.claimReopen(anyString(), anyString(), anyString(), any())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.reopen(ETASK, null, ADMIN, null));
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
        verify(recalcService, never()).recalc(anyString());
    }

    @Test
    void reopen_forceStoppedCycle_rejected() {
        //M2：终态闸走周期行锁读，锁内见到 CSTATE=8 即拒，任务锁都不拿
        when(cycleDao.lockById(CYCLE)).thenReturn(cycle("8"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, null));
        assertTrue(ex.getMessage().contains("评价已收口"));
        verify(etaskDao, never()).lockById(anyString());
        verify(etaskMapper, never()).claimReopen(anyString(), anyString(), anyString(), any());
    }

    @Test
    void reopen_publishedCycle_rejectedAtCycleLock() {
        when(cycleDao.lockById(CYCLE)).thenReturn(cycle("7"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, null));
        assertTrue(ex.getMessage().contains("评价已收口"));
        verify(etaskMapper, never()).claimReopen(anyString(), anyString(), anyString(), any());
    }

    @Test
    void reopen_cycleRowMissingAtLock_rejected() {
        when(cycleDao.lockById(CYCLE)).thenReturn(null);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, null));
        assertTrue(ex.getMessage().contains("考核周期不存在"));
        verify(etaskMapper, never()).claimReopen(anyString(), anyString(), anyString(), any());
    }

    /*--------------------------------- 任务改派 reassign ---------------------------------*/

    @Test
    void reassign_blankLoginOrTarget_rejected() {
        assertThrows(RuntimeException.class, () -> service.reassign(ETASK, NEW_RATER, " "));
        assertThrows(RuntimeException.class, () -> service.reassign(ETASK, "  ", ADMIN));
        verify(etaskMapper, never()).reassignRater(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void reassign_missingOrDeletedTask_rejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.reassign(ETASK, NEW_RATER, ADMIN));
        PerfEtask deleted = etask(LOGIN, "1");
        deleted.setState("9");
        when(etaskDao.lockById(ETASK)).thenReturn(deleted);
        assertThrows(RuntimeException.class, () -> service.reassign(ETASK, NEW_RATER, ADMIN));
    }

    @Test
    void reassign_targetSameAsCurrent_rejected() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reassign(ETASK, LOGIN, ADMIN));
        assertTrue(ex.getMessage().contains("相同"));
        verify(scopeMapper, never()).filterEnabledLoginnames(anyList());
    }

    @Test
    void reassign_accountGateRejectsDisabledUser() {
        when(scopeMapper.filterEnabledLoginnames(anyList())).thenReturn(List.of());
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reassign(ETASK, NEW_RATER, ADMIN));
        assertTrue(ex.getMessage().contains("停用/离职/接口账号"));
        verify(etaskMapper, never()).reassignRater(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void reassign_bizKeyExists_namedConflict() {
        when(etaskMapper.existsByBizKey(SHEET, UNIT, NEW_RATER)).thenReturn(1);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reassign(ETASK, NEW_RATER, ADMIN));
        assertTrue(ex.getMessage().contains("已有评价任务"));
        verify(etaskMapper, never()).reassignRater(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void reassign_siblingTasksInSameGroup_blockedAndNothingMoves() {
        when(etaskMapper.countSiblingTasks(eq(SHEET), eq(GROUP), eq(LOGIN), eq(ETASK))).thenReturn(1);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reassign(ETASK, NEW_RATER, ADMIN));
        assertTrue(ex.getMessage().contains("在途评价任务"));
        verify(scoreMapper, never()).reassignRaterByTask(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString(), anyString());
        verify(etaskMapper, never()).reassignRater(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void reassign_skippedPlaceholder_wrongStateRejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "3"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reassign(ETASK, NEW_RATER, ADMIN));
        assertTrue(ex.getMessage().contains("不允许改派"));
    }

    @Test
    void reassign_openWindow_source1_normalizesWithFlag0_fullMigration() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));

        service.reassign(ETASK, NEW_RATER, ADMIN);

        //S1 修订：开窗改派 reopenFlag=0，任务归一待评；三表迁移顺序 票→动态行→任务
        verify(scoreMapper).reassignRaterByTask(eq(CYCLE), eq(SHEET), eq(UNIT),
                eq(LOGIN), eq(NEW_RATER), anyString(), eq(ADMIN));
        verify(dynitemMapper).reassignOwnerByScope(eq(CYCLE), eq(SHEET), eq(GROUP),
                eq(LOGIN), eq(NEW_RATER), anyString(), eq(ADMIN));
        verify(etaskMapper).reassignRater(eq(ETASK), eq(NEW_RATER), eq(NEW_NAME),
                eq("0"), anyString(), eq(ADMIN));
        verify(sheetMapper).revertToEvalInProgress(eq(SHEET), anyString(), eq(ADMIN));
        verify(auditService).append(eq("ETASK"), eq(ETASK), eq("TASK_REASSIGN"), any(), any(), any());
        verify(recalcService).recalc(SHEET);
    }

    @Test
    void reassign_closedWindow_source4_grantsReopenFlag1() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "4"));
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("3"));

        service.reassign(ETASK, NEW_RATER, ADMIN);

        //关窗改派：新人拿特许交票资格（D-34 标记随迁），CLOSESOURCE 在 SQL 内复位 1
        verify(etaskMapper).reassignRater(eq(ETASK), eq(NEW_RATER), eq(NEW_NAME),
                eq("1"), anyString(), eq(ADMIN));
        verify(sheetMapper).revertToEvalInProgress(eq(SHEET), anyString(), eq(ADMIN));
    }

    @Test
    void reassign_fromSubmitted2_acceptedAndNormalized() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "2"));
        service.reassign(ETASK, NEW_RATER, ADMIN);
        verify(etaskMapper).reassignRater(eq(ETASK), eq(NEW_RATER), eq(NEW_NAME),
                eq("0"), anyString(), eq(ADMIN));
    }

    @Test
    void reassign_zeroScoreAndDynRows_legalWithoutLowerBoundAssertion() {
        //审查 L2：源任务无票/无动态行时迁移语句 0 行合法，不做下限断言，整笔仍成功
        when(scoreMapper.reassignRaterByTask(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn(0);
        when(dynitemMapper.reassignOwnerByScope(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString())).thenReturn(0);

        service.reassign(ETASK, NEW_RATER, ADMIN);

        verify(etaskMapper).reassignRater(eq(ETASK), eq(NEW_RATER), eq(NEW_NAME),
                eq("0"), anyString(), eq(ADMIN));
    }

    @Test
    void reassign_claimReturnsZero_rolledBackBeforeSheetAndAudit() {
        when(etaskMapper.reassignRater(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.reassign(ETASK, NEW_RATER, ADMIN));
        verify(sheetMapper, never()).revertToEvalInProgress(anyString(), anyString(), anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void reassign_duplicateKeyRace_convertedToFriendlyMessage() {
        //预检与 UPDATE 间竞态：uk 撞键裸异常转友好文案，不向界面泄 SQL
        when(etaskMapper.reassignRater(anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString())).thenThrow(new DuplicateKeyException("uk_perf_etask_biz"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reassign(ETASK, NEW_RATER, ADMIN));
        assertTrue(ex.getMessage().contains("已有评价任务"));
        verify(sheetMapper, never()).revertToEvalInProgress(anyString(), anyString(), anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void reassign_waitingWindowAndNoWindow_rejected() {
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("1"));
        assertThrows(RuntimeException.class, () -> service.reassign(ETASK, NEW_RATER, ADMIN));

        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.reassign(ETASK, NEW_RATER, ADMIN));
        verify(etaskMapper, never()).reassignRater(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void reassign_publishedCycle_rejected() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle("7"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reassign(ETASK, NEW_RATER, ADMIN));
        assertTrue(ex.getMessage().contains("评价已收口"));
    }

    /*--------------------------------- F7-S3 刀5b 共评重开 reopen 分流 ---------------------------------*/

    /** 远期合法截止日（yyyyMMdd，恒晚于测试运行日） */
    private static final String FUTURE_D8 = "20991231";

    @Test
    void reopen_shared_closedWindow_missingWinEnd_rejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "4"));
        when(windowMapper.lockByUnit(CYCLE, UNIT)).thenReturn(window("3"));
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, null));
        assertTrue(ex.getMessage().contains("截止日"));
        verify(windowMapper, never()).reopenWindow(anyString(), anyString(), anyString(), anyString());
        verify(etaskMapper, never()).claimReopen(anyString(), anyString(), anyString(), any());
        verify(sharedService, never()).unfreezeOnReopen(anyString(), anyString(), anyString(), any());
    }

    @Test
    void reopen_shared_closedWindow_badFormatAndPastDate_rejected() {
        when(windowMapper.lockByUnit(CYCLE, UNIT)).thenReturn(window("3"));
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());

        RuntimeException bad = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, "2026-12-31"));
        assertTrue(bad.getMessage().contains("yyyyMMdd"));
        RuntimeException past = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, "20000101"));
        //L2：严格未来日口径
        assertTrue(past.getMessage().contains("晚于今天"));
        verify(windowMapper, never()).reopenWindow(anyString(), anyString(), anyString(), anyString());
        verify(etaskMapper, never()).claimReopen(anyString(), anyString(), anyString(), any());
    }

    @Test
    void reopen_shared_closedWindow_todayRejected_tomorrowAccepted() {
        //审查 L2 补测：截止日=今天即拒（不再按时刻放行），明天合法并归一到 235959
        String today = java.time.LocalDate.now()
                .format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        String tomorrow = java.time.LocalDate.now().plusDays(1)
                .format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        when(windowMapper.lockByUnit(CYCLE, UNIT)).thenReturn(window("3"));
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());

        RuntimeException todayEx = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, today));
        assertTrue(todayEx.getMessage().contains("晚于今天"));
        verify(windowMapper, never()).reopenWindow(anyString(), anyString(), anyString(), anyString());

        when(windowMapper.reopenWindow(eq(CYCLE), eq(UNIT), eq(tomorrow + "235959"), anyString()))
                .thenReturn(1);
        service.reopen(ETASK, null, ADMIN, tomorrow);
        verify(windowMapper).reopenWindow(eq(CYCLE), eq(UNIT), eq(tomorrow + "235959"), anyString());
    }

    @Test
    void reopen_shared_closedWindow_futureDate_reopensWindowAndUnfreezesWithoutDraftFlip() {
        //源 2 返工：共评无 perf_score 票，不翻票，只重开窗口+解冻共评行
        when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN, "2"));
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "2"));
        when(windowMapper.lockByUnit(CYCLE, UNIT)).thenReturn(window("3"));
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        when(windowMapper.reopenWindow(eq(CYCLE), eq(UNIT), eq(FUTURE_D8 + "235959"), anyString()))
                .thenReturn(1);
        when(sharedService.unfreezeOnReopen(ETASK, SHEET, GROUP, null)).thenReturn(2);

        service.reopen(ETASK, null, ADMIN, FUTURE_D8);

        //截止日归一到 235959，窗口 3→2
        verify(windowMapper).reopenWindow(eq(CYCLE), eq(UNIT), eq(FUTURE_D8 + "235959"), anyString());
        verify(etaskMapper).claimReopen(eq(ETASK), anyString(), eq(ADMIN), isNull());
        //共评值不随重开翻草稿：票读取/标记零交互
        verify(scoreMapper, never()).listByTask(anyString(), anyString(), anyString());
        verify(scoreMapper, never()).markDraft(anyString(), anyString(), anyString(), anyString());
        verify(dynitemMapper, never()).markDraft(anyList(), anyString(), anyString());
        //解冻按 sheet+group
        verify(sharedService).unfreezeOnReopen(ETASK, SHEET, GROUP, null);
        @SuppressWarnings("rawtypes")
        ArgumentCaptor<Map> afterCap = ArgumentCaptor.forClass(Map.class);
        verify(auditService).append(eq("ETASK"), eq(ETASK), eq("TASK_REOPEN"),
                any(), afterCap.capture(), isNull());
        assertEquals(2, afterCap.getValue().get("shared_unfrozen_rows"));
        assertEquals(Boolean.TRUE, afterCap.getValue().get("window_reopened"));
        verify(recalcService).recalc(SHEET);
    }

    @Test
    void reopen_shared_openWindow_withWinEnd_reschedulesWindowAndKeepsReopenFlow() {
        //挂账1：开窗态重开给日期=顺带改本单元窗口截止日（起始日不动），任务重开主流程照常
        PerfCycleWindow openWindow = window("2");
        openWindow.setWinbegin("20261101000000");
        openWindow.setWinend("20261126235959");
        when(windowMapper.lockByUnit(CYCLE, UNIT)).thenReturn(openWindow);
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        when(windowMapper.reschedule(eq(CYCLE), eq(UNIT), eq("20261101000000"),
                eq(FUTURE_D8 + "235959"), anyString())).thenReturn(1);

        service.reopen(ETASK, null, ADMIN, FUTURE_D8);

        //开窗态走改期 SQL 而非重开窗口 SQL，WSTATE 不变
        verify(windowMapper).reschedule(eq(CYCLE), eq(UNIT), eq("20261101000000"),
                eq(FUTURE_D8 + "235959"), anyString());
        verify(windowMapper, never()).reopenWindow(anyString(), anyString(), anyString(), anyString());
        //催办按窗口复位、窗口侧独立留痕
        verify(etaskMapper).resetWarnedByWindow(eq(CYCLE), eq(UNIT), anyString(), eq(ADMIN));
        verify(auditService).append(eq("CYCLE"), eq(CYCLE), eq("WINDOW_RESCHEDULE"),
                isNull(), any(), isNull());
        //任务重开主流程不受影响
        verify(etaskMapper).claimReopen(eq(ETASK), anyString(), eq(ADMIN), isNull());
        verify(sharedService).unfreezeOnReopen(eq(ETASK), eq(SHEET), eq(GROUP), isNull());
        @SuppressWarnings("rawtypes")
        ArgumentCaptor<Map> afterCap = ArgumentCaptor.forClass(Map.class);
        verify(auditService).append(eq("ETASK"), eq(ETASK), eq("TASK_REOPEN"),
                any(), afterCap.capture(), isNull());
        assertEquals(Boolean.TRUE, afterCap.getValue().get("window_rescheduled"));
        assertEquals(Boolean.FALSE, afterCap.getValue().get("window_reopened"));
    }

    @Test
    void reopen_shared_openWindow_reschedule_auditShapeN4_pinned() {
        //N4 钉形状（重开顺带改期路径）：WINDOW_RESCHEDULE 的 after 为 5 键精简形状，
        //带 via=TASK_REOPEN 来源标记；独立改期的 9 键全量形状见 PerfCycleServiceImplTest
        //同名 N4 用例。将来审计做结构化解析前两形状必须同时兼容，键集合/顺序漂移本测试即红
        PerfCycleWindow openWindow = window("2");
        openWindow.setWinbegin("20261101000000");
        openWindow.setWinend("20261126235959");
        when(windowMapper.lockByUnit(CYCLE, UNIT)).thenReturn(openWindow);
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        when(windowMapper.reschedule(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(1);

        service.reopen(ETASK, null, ADMIN, FUTURE_D8);

        @SuppressWarnings("rawtypes")
        ArgumentCaptor<Map> afterCap = ArgumentCaptor.forClass(Map.class);
        verify(auditService).append(eq("CYCLE"), eq(CYCLE), eq("WINDOW_RESCHEDULE"),
                isNull(), afterCap.capture(), isNull());
        Map<?, ?> after = afterCap.getValue();
        assertEquals(List.of("unit_id", "wstate", "win_end_before", "win_end", "via"),
                List.copyOf(after.keySet()));
        assertEquals(UNIT, after.get("unit_id"));
        assertEquals("2", after.get("wstate"));
        assertEquals("20261126235959", after.get("win_end_before"));
        assertEquals(FUTURE_D8 + "235959", after.get("win_end"));
        assertEquals("TASK_REOPEN", after.get("via"));
        //精简形状不得混入独立改期路径的四个键
        assertFalse(after.containsKey("unit_name"));
        assertFalse(after.containsKey("group_id"));
        assertFalse(after.containsKey("win_begin"));
        assertFalse(after.containsKey("warned_reset"));
    }

    @Test
    void reopen_shared_openWindow_pastDate_rejectedBeforeAnyWrite() {
        //开窗态改期沿用严格未来日尺：过去日在任何写库前被拒
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        //setUp 默认窗口 WSTATE=2
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, "20000101"));
        assertTrue(ex.getMessage().contains("晚于今天"));
        verify(windowMapper, never()).reschedule(anyString(), anyString(), anyString(),
                anyString(), anyString());
        verify(windowMapper, never()).reopenWindow(anyString(), anyString(), anyString(), anyString());
        verify(etaskMapper, never()).claimReopen(anyString(), anyString(), anyString(), any());
    }

    @Test
    void reopen_shared_openWindow_rescheduleReturnsZero_rejected() {
        //并发兜底：条件更新 0 行（窗口刚被关窗定格）→整笔回滚，任务不认领
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        when(windowMapper.reschedule(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(0);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, FUTURE_D8));
        assertTrue(ex.getMessage().contains("窗口截止日调整失败"));
        verify(etaskMapper, never()).claimReopen(anyString(), anyString(), anyString(), any());
        verify(auditService, never()).append(eq("CYCLE"), eq(CYCLE), eq("WINDOW_RESCHEDULE"),
                any(), any(), any());
    }

    @Test
    void reopen_shared_openWindow_noParam_unfreezesWithoutWindowSql() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "4"));
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());

        service.reopen(ETASK, "  请补评  ", ADMIN, null);

        //窗口仍开且未给日期：窗口零触碰，只认领任务+解冻
        verify(windowMapper, never()).reopenWindow(anyString(), anyString(), anyString(), anyString());
        verify(windowMapper, never()).reschedule(anyString(), anyString(), anyString(),
                anyString(), anyString());
        verify(etaskMapper).claimReopen(eq(ETASK), anyString(), eq(ADMIN), eq("请补评"));
        verify(sharedService).unfreezeOnReopen(eq(ETASK), eq(SHEET), eq(GROUP), eq("请补评"));
        @SuppressWarnings("rawtypes")
        ArgumentCaptor<Map> afterCap = ArgumentCaptor.forClass(Map.class);
        verify(auditService).append(eq("ETASK"), eq(ETASK), eq("TASK_REOPEN"),
                any(), afterCap.capture(), eq("请补评"));
        assertEquals(Boolean.FALSE, afterCap.getValue().get("window_rescheduled"));
    }

    @Test
    void reopen_shared_missingAndWaitingWindow_rejectedBeforeTaskLock() {
        //独立审查 M1：窗口锁前置后，无窗/待开在锁内当前读阶段拦截，任务锁与后续写库均不发生
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        when(windowMapper.lockByUnit(CYCLE, UNIT)).thenReturn(null);
        RuntimeException missing = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, FUTURE_D8));
        assertTrue(missing.getMessage().contains("评价窗口不存在"));
        verify(etaskDao, never()).lockById(anyString());

        when(windowMapper.lockByUnit(CYCLE, UNIT)).thenReturn(window("1"));
        RuntimeException waiting = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, FUTURE_D8));
        assertTrue(waiting.getMessage().contains("尚未开放"));
        verify(etaskMapper, never()).claimReopen(anyString(), anyString(), anyString(), any());
        verify(windowMapper, never()).reopenWindow(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void reopen_shared_windowLockAcquiredBeforeTaskLock_inOrder() {
        //独立审查 M1：共评重开锁序固定为 周期→窗口→任务（C→W→E），防重构回退成 E→W 反向边；
        //mock 环境无真实 InnoDB 锁，本用例只守护调用顺序，真实并发证据靠真机双关复验
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());

        service.reopen(ETASK, null, ADMIN, null);

        InOrder inOrder = inOrder(cycleDao, windowMapper, etaskDao);
        inOrder.verify(cycleDao).lockById(CYCLE);
        inOrder.verify(windowMapper).lockByUnit(CYCLE, UNIT);
        inOrder.verify(etaskDao).lockById(ETASK);
        //开窗态留空：窗口行只锁不改，零窗口写 SQL
        verify(windowMapper, never()).reschedule(anyString(), anyString(), anyString(),
                anyString(), anyString());
        verify(windowMapper, never()).reopenWindow(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void reopen_nonShared_withWinEnd_rejected() {
        //groupDao 默认返 null=非共评：新截止日参数不受理
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reopen(ETASK, null, ADMIN, FUTURE_D8));
        assertTrue(ex.getMessage().contains("无需提供"));
        verify(sharedService, never()).unfreezeOnReopen(anyString(), anyString(), anyString(), any());
        verify(windowMapper, never()).reopenWindow(anyString(), anyString(), anyString(), anyString());
    }

    /*--------------------------------- F7-S3 刀5b 共评单人指派 shared-assign ---------------------------------*/

    @Test
    void assignSharedRater_happy_onlyRaterColumnsMove() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        when(etaskMapper.reassignSharedRater(eq(ETASK), eq(NEW_RATER), eq(NEW_NAME),
                anyString(), eq(ADMIN))).thenReturn(1);

        service.assignSharedRater(ETASK, NEW_RATER, ADMIN);

        verify(etaskMapper).reassignSharedRater(eq(ETASK), eq(NEW_RATER), eq(NEW_NAME),
                anyString(), eq(ADMIN));
        //票/动态行零迁移，老改派语句零调用
        verify(scoreMapper, never()).reassignRaterByTask(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString(), anyString());
        verify(dynitemMapper, never()).reassignOwnerByScope(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString(), anyString());
        verify(etaskMapper, never()).reassignRater(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
        verify(auditService).append(eq("ETASK"), eq(ETASK), eq("ETASK_ASSIGN"), any(), any(), any());
        //共评值不随责任人变化，不重算
        verify(recalcService, never()).recalc(anyString());
    }

    @Test
    void assignSharedRater_nonShared_rejected() {
        //groupDao 默认 null
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignSharedRater(ETASK, NEW_RATER, ADMIN));
        assertTrue(ex.getMessage().contains("共评"));
        verify(etaskMapper, never()).reassignSharedRater(anyString(), anyString(), anyString(),
                anyString(), anyString());
    }

    @Test
    void assignSharedRater_submittedTask_mustReopenFirst() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "2"));
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignSharedRater(ETASK, NEW_RATER, ADMIN));
        assertTrue(ex.getMessage().contains("先重开"));
        verify(etaskMapper, never()).reassignSharedRater(anyString(), anyString(), anyString(),
                anyString(), anyString());
    }

    @Test
    void assignSharedRater_closedWindow_rejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("3"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignSharedRater(ETASK, NEW_RATER, ADMIN));
        assertTrue(ex.getMessage().contains("窗口开放期"));
        verify(etaskMapper, never()).reassignSharedRater(anyString(), anyString(), anyString(),
                anyString(), anyString());
    }

    @Test
    void assignSharedRater_sameTarget_rejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignSharedRater(ETASK, LOGIN, ADMIN));
        assertTrue(ex.getMessage().contains("相同"));
        verify(etaskMapper, never()).reassignSharedRater(anyString(), anyString(), anyString(),
                anyString(), anyString());
    }

    @Test
    void assignSharedRater_disabledAccount_rejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        when(scopeMapper.filterEnabledLoginnames(List.of(NEW_RATER))).thenReturn(List.of());

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignSharedRater(ETASK, NEW_RATER, ADMIN));
        assertTrue(ex.getMessage().contains("停用"));
        verify(etaskMapper, never()).reassignSharedRater(anyString(), anyString(), anyString(),
                anyString(), anyString());
    }

    @Test
    void assignSharedRater_bizKeyConflict_rejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        when(etaskMapper.existsByBizKey(SHEET, UNIT, NEW_RATER)).thenReturn(1);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignSharedRater(ETASK, NEW_RATER, ADMIN));
        assertTrue(ex.getMessage().contains("已有评价任务"));
        verify(etaskMapper, never()).reassignSharedRater(anyString(), anyString(), anyString(),
                anyString(), anyString());
    }

    @Test
    void assignSharedRater_claimReturnsZero_noAudit() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        when(etaskMapper.reassignSharedRater(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(0);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignSharedRater(ETASK, NEW_RATER, ADMIN));
        assertTrue(ex.getMessage().contains("状态已变更"));
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    private PerfGroup sharedGroup() {
        PerfGroup g = new PerfGroup();
        g.setId(GROUP);
        g.setGrouptype("4");
        return g;
    }

    /*--------------------------------- 人工关闭 manualClose ---------------------------------*/

    @Test
    void manualClose_blankLogin_rejected() {
        assertThrows(RuntimeException.class, () -> service.manualClose(ETASK, null, " "));
        verify(etaskMapper, never()).claimManualClose(anyString(), anyString(), anyString(), any());
    }

    @Test
    void manualClose_missingOrDeletedTask_rejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.manualClose(ETASK, null, ADMIN));
        PerfEtask deleted = etask(LOGIN, "1");
        deleted.setState("9");
        when(etaskDao.lockById(ETASK)).thenReturn(deleted);
        assertThrows(RuntimeException.class, () -> service.manualClose(ETASK, null, ADMIN));
    }

    @Test
    void manualClose_submittedTask_wrongStateRejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "2"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.manualClose(ETASK, null, ADMIN));
        assertTrue(ex.getMessage().contains("仅待评任务"));
        verify(etaskMapper, never()).claimManualClose(anyString(), anyString(), anyString(), any());
    }

    @Test
    void manualClose_siblingTasks_blockedBeforeDraftCleanup() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));
        when(etaskMapper.countSiblingTasks(eq(SHEET), eq(GROUP), eq(LOGIN), eq(ETASK))).thenReturn(1);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.manualClose(ETASK, null, ADMIN));
        assertTrue(ex.getMessage().contains("在途评价任务"));
        verify(scoreMapper, never()).deleteDraftByTask(anyString(), anyString(), anyString());
        verify(etaskMapper, never()).claimManualClose(anyString(), anyString(), anyString(), any());
    }

    @Test
    void manualClose_happy_openWindow_clearsDraftsAndClaims() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));

        service.manualClose(ETASK, "  无需填写  ", ADMIN);

        verify(scoreMapper).deleteDraftByTask(SHEET, UNIT, LOGIN);
        verify(dynitemMapper).deleteDraftByOwnerWithGuard(eq(CYCLE), eq(SHEET), eq(GROUP),
                eq(LOGIN), eq(ETASK));
        //1→4、CLOSESOURCE=2、同语句清两标记，NOTE 落 trim 后原因
        verify(etaskMapper).claimManualClose(eq(ETASK), anyString(), eq(ADMIN), eq("无需填写"));
        verify(auditService).append(eq("ETASK"), eq(ETASK), eq("TASK_CLOSE"), any(), any(), any());
        verify(recalcService).recalc(SHEET);
    }

    @Test
    void manualClose_reopenedTicketInClosedWindow_allowed() {
        //审查 M4 修正：关窗期重开票（TSTATE=1+REOPENFLAG=1）人工关闭必须可达，且同语句清标记
        PerfEtask reopened = etask(LOGIN, "1");
        reopened.setReopenflag("1");
        when(etaskDao.lockById(ETASK)).thenReturn(reopened);
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("3"));

        service.manualClose(ETASK, null, ADMIN);

        verify(etaskMapper).claimManualClose(eq(ETASK), anyString(), eq(ADMIN), isNull());
    }

    @Test
    void manualClose_blankReason_persistsNull() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));
        service.manualClose(ETASK, "  ", ADMIN);
        verify(etaskMapper).claimManualClose(eq(ETASK), anyString(), eq(ADMIN), isNull());
    }

    @Test
    void manualClose_reasonTooLong_rejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.manualClose(ETASK, "x".repeat(513), ADMIN));
        assertTrue(ex.getMessage().contains("512"));
        verify(etaskMapper, never()).claimManualClose(anyString(), anyString(), anyString(), any());
    }

    @Test
    void manualClose_claimReturnsZero_noAuditNoRecalc() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));
        when(etaskMapper.claimManualClose(anyString(), anyString(), anyString(), any())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.manualClose(ETASK, null, ADMIN));
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
        verify(recalcService, never()).recalc(anyString());
    }

    @Test
    void manualClose_forceStoppedCycle_rejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));
        when(cycleDao.findById(CYCLE)).thenReturn(cycle("8"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.manualClose(ETASK, null, ADMIN));
        assertTrue(ex.getMessage().contains("评价已收口"));
        verify(scoreMapper, never()).deleteDraftByTask(anyString(), anyString(), anyString());
    }

    /*--------------------------------- helpers ---------------------------------*/

    private PerfEtask etask(String raterKey, String tstate) {
        PerfEtask e = new PerfEtask();
        e.setId(ETASK);
        e.setState("1");
        e.setCycleid(CYCLE);
        e.setSheetid(SHEET);
        e.setGroupid(GROUP);
        e.setUnitid(UNIT);
        e.setRaterkey(raterKey);
        e.setRatername(raterKey);
        e.setTstate(tstate);
        e.setAnonymous("0");
        e.setReopenflag("0");
        e.setForceflag("0");
        e.setClosesource("1");
        return e;
    }

    private PerfCycleWindow window(String wstate) {
        PerfCycleWindow w = new PerfCycleWindow();
        w.setWstate(wstate);
        return w;
    }

    private PerfCycle cycle(String cstate) {
        PerfCycle c = new PerfCycle();
        c.setState("1");
        c.setCstate(cstate);
        return c;
    }

    private PerfScore scoreRow(String submitted) {
        PerfScore s = new PerfScore();
        s.setSheetid(SHEET);
        s.setUnitid(UNIT);
        s.setRaterkey(LOGIN);
        s.setSubmitted(submitted);
        return s;
    }
}
