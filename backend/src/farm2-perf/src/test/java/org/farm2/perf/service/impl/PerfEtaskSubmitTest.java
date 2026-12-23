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
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.dto.etask.DraftSaveDto;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfEtaskServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F3-1 M3c-4 提交/撤回/退回/强制放行写路径单测。
 * 锁顺序、条件认领 0 行、行数断言、两谓词串联、afterCommit 重算注册全在本类锁行为；
 * SQL 文本与真机并发归冒烟清单。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfEtaskSubmitTest {

    private static final String LOGIN = "user001";
    private static final String ADMIN = "admin001";
    private static final String OTHER = "rater-other";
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
    @Mock private org.farm2.perf.service.PerfSharedServiceInter sharedService;

    private PerfEtaskServiceInter service;

    @BeforeEach
    void setUp() {
        service = new PerfEtaskServiceImpl(etaskDao, sheetDao, cycleDao, windowDao, windowMapper,
                scoreMapper, dynitemMapper, etaskMapper, sheetMapper,
                schemeAssembler, schemeSnapshotLoader, prereqGuard, valueValidator,
                draftWriter, auditService, recalcService, schemeViewAssembler, eunitDao, groupDao,
                resolveFailMapper, scopeMapper, etaskFactory, runtimeWriter, attachmentService,
                sharedService);
        //F3-3 取票附件回显默认空集合短路（本类测提交链路，不触达附件装配）
        lenient().when(attachmentService.collectFileValueKeys(any())).thenReturn(java.util.Set.of());
        lenient().when(attachmentService.resolveRowMetas(anyList(), any())).thenReturn(java.util.Map.of());

        lenient().when(etaskDao.lockById(ETASK)).thenReturn(etask(LOGIN, "1"));
        lenient().when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN, "2"));
        lenient().when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("2"));
        lenient().when(windowMapper.lockOpenUnitWindows(eq(CYCLE), any())).thenReturn(List.of(window("2")));
        PerfCycle activeCycle = new PerfCycle();
        activeCycle.setState("1");
        activeCycle.setCstate("4");
        lenient().when(cycleDao.findById(CYCLE)).thenReturn(activeCycle);
        lenient().when(cycleDao.lockById(CYCLE))
                .thenAnswer(inv -> cycleDao.findById(inv.getArgument(0)));
        lenient().when(schemeAssembler.assemble(any(PerfCycle.class), any())).thenReturn(scheme());
        lenient().when(schemeSnapshotLoader.buildUniverse(any())).thenReturn(java.util.Map.of());
        lenient().when(prereqGuard.check(any(), any()))
                .thenReturn(new PrereqGuard.Result(true, List.of()));
        lenient().when(valueValidator.validateDraft(any(), any(), anyString(), any())).thenReturn(List.of());
        lenient().when(valueValidator.validateCoverage(any(), any(), anyString(), anyString(), any()))
                .thenReturn(List.of());
        lenient().when(valueValidator.validateRequired(any(), any(), anyString(), any())).thenReturn(List.of());
        lenient().when(etaskMapper.claimSubmit(anyString(), anyString(), anyString())).thenReturn(1);
        lenient().when(etaskMapper.claimWithdraw(anyString(), anyString(), anyString())).thenReturn(1);
        lenient().when(etaskMapper.claimReturn(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        lenient().when(etaskMapper.clearSubmitFlags(anyString(), anyString(), anyString())).thenReturn(1);
        lenient().when(etaskMapper.forceFlag(anyString(), anyString(), anyString())).thenReturn(1);
        lenient().when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of());
        lenient().when(dynitemMapper.listIdsByOwner(anyString(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(List.of());
    }

    /*--------------------------------- F7-S3 老写端点共评组门禁（审查 M3 前拉） ---------------------------------*/

    @Test
    void saveDraft_sharedGroup_rejected() {
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.saveDraft(dto(), LOGIN));
        assertTrue(ex.getMessage().contains("共评"));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void submit_sharedGroup_rejected() {
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.submit(dto(), LOGIN));
        assertTrue(ex.getMessage().contains("共评"));
        verify(draftWriter, never()).write(any(), any(), any(), any());
        verify(etaskMapper, never()).claimSubmit(anyString(), anyString(), anyString());
    }

    @Test
    void withdraw_sharedGroup_rejected() {
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.withdraw(ETASK, LOGIN));
        assertTrue(ex.getMessage().contains("共评"));
        verify(etaskMapper, never()).claimWithdraw(anyString(), anyString(), anyString());
    }

    /*--------------------------------- F7-S3 刀5b 管理员四禁（退回/强制放行/改派/集合指派） ---------------------------------*/

    @Test
    void ticketReturn_sharedGroup_rejected() {
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.ticketReturn(ETASK, "请返工", ADMIN));
        assertTrue(ex.getMessage().contains("共评"));
        verify(etaskMapper, never()).claimReturn(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void forcePrereq_sharedGroup_rejected() {
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.forcePrereq(ETASK, ADMIN));
        assertTrue(ex.getMessage().contains("共评"));
        verify(etaskMapper, never()).forceFlag(anyString(), anyString(), anyString());
    }

    @Test
    void reassign_sharedGroup_rejected() {
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reassign(ETASK, OTHER, ADMIN));
        assertTrue(ex.getMessage().contains("共评"));
        verify(etaskMapper, never()).reassignRater(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void assignUnitRaters_sharedGroup_rejected() {
        when(groupDao.findById(GROUP)).thenReturn(sharedGroup());
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assignUnitRaters(ETASK, List.of("u9"), ADMIN));
        assertTrue(ex.getMessage().contains("共评"));
        verify(etaskMapper, never()).reassignRater(anyString(), anyString(), anyString(),
                anyString(), anyString(), anyString());
    }

    private PerfGroup sharedGroup() {
        PerfGroup g = new PerfGroup();
        g.setId(GROUP);
        g.setGrouptype("4");
        return g;
    }

    /*--------------------------------- submit 谓词与校验 ---------------------------------*/

    @Test
    void submit_blankLogin_rejected() {
        assertThrows(RuntimeException.class, () -> service.submit(dto(), "  "));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void submit_lockReturnsNull_rejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void submit_notOwner_rejected() {
        when(etaskDao.lockById(ETASK)).thenReturn(etask(OTHER, "1"));
        assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void submit_notPendingState_rejected() {
        PerfEtask submitted = etask(LOGIN, "2");
        when(etaskDao.lockById(ETASK)).thenReturn(submitted);
        assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void submit_closedWindowWithoutReopenFlag_rejected() {
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("3"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        assertTrue(ex.getMessage().contains("未开放或已关闭"));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void submit_noWindowRow_rejected() {
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void submit_waitingWindow_rejected() {
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("1"));
        assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void submit_closedWindowWithReopenFlag_passesD30Predicate() {
        PerfEtask reopened = etask(LOGIN, "1");
        reopened.setReopenflag("1");
        when(etaskDao.lockById(ETASK)).thenReturn(reopened);
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("3"));

        service.submit(dto(), LOGIN);

        //D-30 特许：关窗+REOPENFLAG 仍走到认领与审计
        verify(etaskMapper).claimSubmit(eq(ETASK), eq(LOGIN), anyString());
        verify(auditService).append(eq("ETASK"), eq(ETASK), eq("TASK_SUBMIT"), any(), any(), any());
    }

    @Test
    void submit_guardNotReady_rejectedWithBlockerNames() {
        when(prereqGuard.check(any(), any()))
                .thenReturn(new PrereqGuard.Result(false, List.of("自评单元")));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        assertTrue(ex.getMessage().contains("自评单元"));
        verify(draftWriter, never()).write(any(), any(), any(), any());
        verify(etaskMapper, never()).claimSubmit(anyString(), anyString(), anyString());
    }

    @Test
    void submit_draftValidationFails_rejected() {
        when(valueValidator.validateDraft(any(), any(), anyString(), any()))
                .thenReturn(List.of("字段[分数]超过上限100"));
        assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void submit_requiredValidationFails_rejected() {
        when(valueValidator.validateRequired(any(), any(), anyString(), any()))
                .thenReturn(List.of("指标[ind1]必填字段缺失：得分"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        assertTrue(ex.getMessage().contains("必填字段缺失"));
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    @Test
    void submit_coverageValidationFails_rejectedM1() {
        //M1：直调 API 裁剪 items，覆盖性核对在写入前拦下
        when(valueValidator.validateCoverage(any(), any(), anyString(), anyString(), any()))
                .thenReturn(List.of("指标[ind2]未提交：本单元应评指标缺失"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        assertTrue(ex.getMessage().contains("未提交"));
        verify(draftWriter, never()).write(any(), any(), any(), any());
        verify(etaskMapper, never()).claimSubmit(anyString(), anyString(), anyString());
    }

    @Test
    void submit_reopenFlagDoesNotBypassGuard_d36Matrix() {
        //D-36 必测矩阵格：REOPENFLAG=1 只解 D-30 特许谓词，不豁免 D-26 护栏，两谓词串联各自报错
        PerfEtask reopened = etask(LOGIN, "1");
        reopened.setReopenflag("1");
        when(etaskDao.lockById(ETASK)).thenReturn(reopened);
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("3"));
        when(prereqGuard.check(any(), any()))
                .thenReturn(new PrereqGuard.Result(false, List.of("自评单元")));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        assertTrue(ex.getMessage().contains("自评单元"));
        verify(etaskMapper, never()).claimSubmit(anyString(), anyString(), anyString());
    }

    @Test
    void submit_staleEtag_rejectedBeforeWrite() {
        //D-42：服务端票行 etag 已推进，客户端持旧值，行锁内比对拦截
        PerfScore withEtag = scoreRow("0");
        withEtag.setEtime("20261107120000");
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of(withEtag));
        DraftSaveDto stale = dto();
        stale.setEtag("stale-etag");

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.submit(stale, LOGIN));
        assertTrue(ex.getMessage().contains("内容已在他处修改"));
        verify(draftWriter, never()).write(any(), any(), any(), any());
        verify(etaskMapper, never()).claimSubmit(anyString(), anyString(), anyString());
    }

    /*--------------------------------- submit 翻转与认领 ---------------------------------*/

    @Test
    void submit_claimReturnsZero_fullRollbackSignals() {
        when(etaskMapper.claimSubmit(anyString(), anyString(), anyString())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        verify(etaskMapper, never()).clearSubmitFlags(anyString(), anyString(), anyString());
        verify(sheetMapper, never()).advanceToEvalInProgress(anyString(), anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
        verify(recalcService, never()).recalc(anyString());
    }

    @Test
    void submit_scoreFlipRowMismatch_throwsBeforeClaim() {
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of(scoreRow("0")));
        when(scoreMapper.markSubmitted(anyString(), anyString(), anyString(), anyString())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        verify(etaskMapper, never()).claimSubmit(anyString(), anyString(), anyString());
    }

    @Test
    void submit_dynFlipRowMismatch_throwsBeforeClaim() {
        when(dynitemMapper.listIdsByOwner(eq(CYCLE), eq(SHEET), eq(GROUP), eq(LOGIN), eq("1")))
                .thenReturn(List.of("d1"));
        when(dynitemMapper.markFormal(any(), anyString(), anyString())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        verify(etaskMapper, never()).claimSubmit(anyString(), anyString(), anyString());
    }

    @Test
    void submit_lockedScoreRowBreaksInvariant_throws() {
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of(scoreRow("1")));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        assertTrue(ex.getMessage().contains("已锁定票行"));
        verify(scoreMapper, never()).markSubmitted(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void submit_emptyTicket_flipCallsShortCircuitedButClaimProceeds() {
        service.submit(dto(), LOGIN);
        verify(scoreMapper, never()).markSubmitted(anyString(), anyString(), anyString(), anyString());
        verify(dynitemMapper, never()).markFormal(any(), anyString(), anyString());
        verify(etaskMapper).claimSubmit(eq(ETASK), eq(LOGIN), anyString());
        verify(etaskMapper).clearSubmitFlags(eq(ETASK), anyString(), eq(LOGIN));
        verify(sheetMapper).advanceToEvalInProgress(eq(SHEET), anyString());
    }

    @Test
    void submit_happyPath_fullOrchestrationAndAfterCommitRecalc() {
        PerfScore draft = scoreRow("0");
        draft.setEtime("20261107120000");
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of(draft));
        when(scoreMapper.markSubmitted(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(dynitemMapper.listIdsByOwner(eq(CYCLE), eq(SHEET), eq(GROUP), eq(LOGIN), eq("1")))
                .thenReturn(List.of("d1", "d2"));
        when(dynitemMapper.markFormal(any(), anyString(), anyString())).thenReturn(2);
        //D-42：服务端当前 etag=20261107120000，客户端必须携带同值才放行
        DraftSaveDto happyDto = dto();
        happyDto.setEtag("20261107120000");

        try (MockedStatic<TransactionSynchronizationManager> ms = mockStatic(TransactionSynchronizationManager.class)) {
            ms.when(TransactionSynchronizationManager::isSynchronizationActive).thenReturn(true);
            ArgumentCaptor<TransactionSynchronization> syncCap =
                    ArgumentCaptor.forClass(TransactionSynchronization.class);
            ms.when(() -> TransactionSynchronizationManager.registerSynchronization(syncCap.capture()))
                    .thenAnswer(inv -> null);

            String etag = service.submit(happyDto, LOGIN);

            //etag=票行最大 ETIME
            assertEquals("20261107120000", etag);
            //全量落库先行
            verify(draftWriter).write(any(), any(), any(), any());
            //M10：动态行 ID 查询硬带 GROUPID+ROWSTATE=1
            verify(dynitemMapper).listIdsByOwner(CYCLE, SHEET, GROUP, LOGIN, "1");
            verify(dynitemMapper).markFormal(eq(List.of("d1", "d2")), eq(LOGIN), anyString());
            //认领→清标记→sheet 推进顺序
            InOrder inOrder = inOrder(etaskMapper, sheetMapper, auditService);
            inOrder.verify(etaskMapper).claimSubmit(eq(ETASK), eq(LOGIN), anyString());
            inOrder.verify(etaskMapper).clearSubmitFlags(eq(ETASK), anyString(), eq(LOGIN));
            inOrder.verify(sheetMapper).advanceToEvalInProgress(eq(SHEET), anyString());
            inOrder.verify(auditService).append(eq("ETASK"), eq(ETASK), eq("TASK_SUBMIT"),
                    any(), any(), any());
            //afterCommit 回调内才重算
            verify(recalcService, never()).recalc(anyString());
            syncCap.getValue().afterCommit();
            verify(recalcService).recalc(SHEET);
        }
    }

    /*--------------------------------- withdraw ---------------------------------*/

    @Test
    void withdraw_blankLogin_rejected() {
        assertThrows(RuntimeException.class, () -> service.withdraw(ETASK, " "));
        verify(etaskMapper, never()).claimWithdraw(anyString(), anyString(), anyString());
    }

    @Test
    void withdraw_notOwner_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(etask(OTHER, "2"));
        assertThrows(RuntimeException.class, () -> service.withdraw(ETASK, LOGIN));
        verify(etaskMapper, never()).claimWithdraw(anyString(), anyString(), anyString());
    }

    @Test
    void withdraw_wrongState_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN, "1"));
        assertThrows(RuntimeException.class, () -> service.withdraw(ETASK, LOGIN));
        verify(windowMapper, never()).lockOpenUnitWindows(anyString(), any());
    }

    @Test
    void withdraw_closedWindow_l3PreReadRejects() {
        when(windowMapper.lockOpenUnitWindows(eq(CYCLE), any())).thenReturn(List.of());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("3"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.withdraw(ETASK, LOGIN));
        assertTrue(ex.getMessage().contains("已关闭"));
        verify(etaskMapper, never()).claimWithdraw(anyString(), anyString(), anyString());
    }

    @Test
    void withdraw_noWindowRow_rejected() {
        when(windowMapper.lockOpenUnitWindows(eq(CYCLE), any())).thenReturn(List.of());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.withdraw(ETASK, LOGIN));
        verify(etaskMapper, never()).claimWithdraw(anyString(), anyString(), anyString());
    }

    @Test
    void withdraw_waitingWindow_rejected() {
        when(windowMapper.lockOpenUnitWindows(eq(CYCLE), any())).thenReturn(List.of());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("1"));
        assertThrows(RuntimeException.class, () -> service.withdraw(ETASK, LOGIN));
        verify(etaskMapper, never()).claimWithdraw(anyString(), anyString(), anyString());
    }

    @Test
    void withdraw_claimReturnsZero_rejected() {
        when(etaskMapper.claimWithdraw(anyString(), anyString(), anyString())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.withdraw(ETASK, LOGIN));
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void withdraw_scoreFlipMismatch_throws() {
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of(scoreRow("1")));
        when(scoreMapper.markDraft(anyString(), anyString(), anyString(), anyString())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.withdraw(ETASK, LOGIN));
    }

    @Test
    void withdraw_happyPath_windowLockedFirstAndRecalcAfterCommit() {
        when(scoreMapper.listByTask(SHEET, UNIT, LOGIN)).thenReturn(List.of(scoreRow("1")));
        when(scoreMapper.markDraft(anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(dynitemMapper.listIdsByOwner(eq(CYCLE), eq(SHEET), eq(GROUP), eq(LOGIN), eq("2")))
                .thenReturn(List.of("d1"));
        when(dynitemMapper.markDraft(any(), anyString(), anyString())).thenReturn(1);

        service.withdraw(ETASK, LOGIN);

        //锁顺序：窗口行 FOR UPDATE → etask 条件认领
        InOrder inOrder = inOrder(windowMapper, etaskMapper);
        inOrder.verify(windowMapper).lockOpenUnitWindows(eq(CYCLE), any());
        inOrder.verify(etaskMapper).claimWithdraw(eq(ETASK), eq(LOGIN), anyString());
        //sheet 表态不回退
        verify(sheetMapper, never()).advanceToEvalInProgress(anyString(), anyString());
        verify(dynitemMapper).markDraft(eq(List.of("d1")), eq(LOGIN), anyString());
        verify(auditService).append(eq("ETASK"), eq(ETASK), eq("TASK_WITHDRAW"), any(), any(), any());
        //无事务同步上下文走直调兜底
        verify(recalcService).recalc(SHEET);
    }

    /*--------------------------------- ticketReturn ---------------------------------*/

    @Test
    void return_blankReason_rejected() {
        assertThrows(RuntimeException.class, () -> service.ticketReturn(ETASK, "  ", ADMIN));
        verify(etaskMapper, never()).claimReturn(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void return_reasonTooLong_rejected() {
        String tooLong = "x".repeat(513);
        assertThrows(RuntimeException.class, () -> service.ticketReturn(ETASK, tooLong, ADMIN));
        verify(etaskMapper, never()).claimReturn(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void return_wrongState_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN, "1"));
        assertThrows(RuntimeException.class, () -> service.ticketReturn(ETASK, "请重填", ADMIN));
        verify(etaskMapper, never()).claimReturn(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void return_closedWindow_rejected() {
        when(windowMapper.lockOpenUnitWindows(eq(CYCLE), any())).thenReturn(List.of());
        when(windowDao.findByUnitAnyState(CYCLE, UNIT)).thenReturn(window("3"));
        assertThrows(RuntimeException.class, () -> service.ticketReturn(ETASK, "请重填", ADMIN));
        verify(etaskMapper, never()).claimReturn(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void return_claimReturnsZero_rejected() {
        when(etaskMapper.claimReturn(anyString(), anyString(), anyString(), anyString())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.ticketReturn(ETASK, "请重填", ADMIN));
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void return_missingTask_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.ticketReturn(ETASK, "请重填", ADMIN));
    }

    @Test
    void return_happyPath_adminOperatesOnOtherOwnersTicket() {
        PerfEtask owned = etask(OTHER, "2");
        when(etaskDao.findById(ETASK)).thenReturn(owned);
        when(scoreMapper.listByTask(SHEET, UNIT, OTHER)).thenReturn(List.of(scoreRow("1")));
        when(scoreMapper.markDraft(anyString(), anyString(), eq(OTHER), anyString())).thenReturn(1);

        service.ticketReturn(ETASK, "  请重新填写  ", ADMIN);

        //trim 后原因落 NOTE；操作人=管理员，票行翻转按任务属主
        verify(etaskMapper).claimReturn(eq(ETASK), eq("请重新填写"), anyString(), eq(ADMIN));
        verify(scoreMapper).markDraft(eq(SHEET), eq(UNIT), eq(OTHER), anyString());
        verify(auditService).append(eq("ETASK"), eq(ETASK), eq("TASK_RETURN"),
                any(), any(), eq("请重新填写"));
        verify(recalcService).recalc(SHEET);
    }

    /*--------------------------------- forcePrereq ---------------------------------*/

    @Test
    void forcePrereq_happy_setsFlagAndAuditsWithoutRecalc() {
        when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN, "1"));
        service.forcePrereq(ETASK, ADMIN);
        verify(etaskMapper).forceFlag(eq(ETASK), anyString(), eq(ADMIN));
        verify(auditService).append(eq("ETASK"), eq(ETASK), eq("FORCE_PREREQ"),
                any(), any(), any());
        //不推任务态、不重算、不看窗口
        verify(recalcService, never()).recalc(anyString());
        verify(windowMapper, never()).lockOpenUnitWindows(anyString(), any());
    }

    @Test
    void forcePrereq_submittedTask_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN, "2"));
        assertThrows(RuntimeException.class, () -> service.forcePrereq(ETASK, ADMIN));
        verify(etaskMapper, never()).forceFlag(anyString(), anyString(), anyString());
    }

    @Test
    void forcePrereq_zeroRows_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(etask(LOGIN, "1"));
        when(etaskMapper.forceFlag(anyString(), anyString(), anyString())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.forcePrereq(ETASK, ADMIN));
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void forcePrereq_missingTask_rejected() {
        when(etaskDao.findById(ETASK)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.forcePrereq(ETASK, ADMIN));
        verify(etaskMapper, never()).forceFlag(anyString(), anyString(), anyString());
    }

    @Test
    void submit_clearFlagsReturnsZero_throwsBeforeSheetAndAudit() {
        when(etaskMapper.clearSubmitFlags(anyString(), anyString(), anyString())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));
        verify(sheetMapper, never()).advanceToEvalInProgress(anyString(), anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
        verify(recalcService, never()).recalc(anyString());
    }

    @Test
    void withdraw_dynFlipMismatch_throwsBeforeAudit() {
        when(dynitemMapper.listIdsByOwner(eq(CYCLE), eq(SHEET), eq(GROUP), eq(LOGIN), eq("2")))
                .thenReturn(List.of("d1"));
        when(dynitemMapper.markDraft(any(), anyString(), anyString())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.withdraw(ETASK, LOGIN));
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void return_happyPath_flipsFormalDynRowsUnderTaskOwner() {
        //L1④：退回的动态行翻转按任务属主（非管理员），且参数精确
        PerfEtask owned = etask(OTHER, "2");
        when(etaskDao.findById(ETASK)).thenReturn(owned);
        when(dynitemMapper.listIdsByOwner(eq(CYCLE), eq(SHEET), eq(GROUP), eq(OTHER), eq("2")))
                .thenReturn(List.of("d1", "d2"));
        when(dynitemMapper.markDraft(any(), anyString(), anyString())).thenReturn(2);

        service.ticketReturn(ETASK, "请重填", ADMIN);

        verify(dynitemMapper).markDraft(eq(List.of("d1", "d2")), eq(OTHER), anyString());
        verify(recalcService).recalc(SHEET);
    }

    @Test
    void return_reasonExactly512Chars_accepted() {
        String reason = "x".repeat(512);
        service.ticketReturn(ETASK, reason, ADMIN);
        verify(etaskMapper).claimReturn(eq(ETASK), eq(reason), anyString(), eq(ADMIN));
    }

    @Test
    void forcePrereq_deletedTask_rejected() {
        PerfEtask deleted = etask(LOGIN, "1");
        deleted.setState("9");
        when(etaskDao.findById(ETASK)).thenReturn(deleted);
        assertThrows(RuntimeException.class, () -> service.forcePrereq(ETASK, ADMIN));
        verify(etaskMapper, never()).forceFlag(anyString(), anyString(), anyString());
    }

    /*--------------------------------- helpers ---------------------------------*/

    @Test
    void submit_afterBaseline_rejectedBeforeTaskOrTicketWrite() {
        PerfCycle closed = new PerfCycle();
        closed.setState("1");
        closed.setCstate("5");
        when(cycleDao.lockById(CYCLE)).thenReturn(closed);

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.submit(dto(), LOGIN));

        assertTrue(error.getMessage().contains("评价已收口"));
        verify(etaskDao, never()).lockById(anyString());
        verify(draftWriter, never()).write(any(), any(), any(), any());
    }

    private DraftSaveDto dto() {
        DraftSaveDto dto = new DraftSaveDto();
        dto.setEtaskId(ETASK);
        dto.setItems(List.of());
        return dto;
    }

    private PerfEtask etask(String raterKey, String tstate) {
        PerfEtask e = new PerfEtask();
        e.setId(ETASK);
        e.setState("1");
        e.setCycleid(CYCLE);
        e.setSheetid(SHEET);
        e.setGroupid(GROUP);
        e.setUnitid(UNIT);
        e.setRaterkey(raterKey);
        e.setTstate(tstate);
        e.setAnonymous("0");
        e.setReopenflag("0");
        e.setForceflag("0");
        return e;
    }

    private PerfCycleWindow window(String wstate) {
        PerfCycleWindow w = new PerfCycleWindow();
        w.setWstate(wstate);
        return w;
    }

    private PerfScore scoreRow(String submitted) {
        PerfScore s = new PerfScore();
        s.setSheetid(SHEET);
        s.setUnitid(UNIT);
        s.setRaterkey(LOGIN);
        s.setSubmitted(submitted);
        return s;
    }

    private Scheme scheme() {
        Scheme scheme = new Scheme();
        Scheme.Group g = new Scheme.Group();
        g.setId(GROUP);
        scheme.setGroups(List.of(g));
        Scheme.Unit u = new Scheme.Unit();
        u.setId(UNIT);
        u.setName("主管评价");
        scheme.setUnits(List.of(u));
        Scheme.Gitem gi = new Scheme.Gitem();
        gi.setId("gi1");
        gi.setGroupId(GROUP);
        gi.setIndkey("ind1");
        gi.setDynamicadd("1");
        scheme.setGitems(List.of(gi));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }
}
