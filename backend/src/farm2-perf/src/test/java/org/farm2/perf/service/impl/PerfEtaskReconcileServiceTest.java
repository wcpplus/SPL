package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.rater.ReconcileSummary;
import org.farm2.perf.dto.rater.SheetUnitKey;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.resolve.RaterResolveResult;
import org.farm2.perf.service.resolve.PerfRaterResolver;
import org.farm2.perf.service.resolve.ResolveContext;
import org.farm2.perf.service.resolve.ResolveContextFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F2b-2 评价任务对账矩阵：BUILD/SKIP/MANUAL/EXTRACT 四动作 × 任务四态全格、
 * 统一已交护栏（整笔回滚列名/匿名脱敏/冲突全收集）、NONE 占位双向转换、
 * 台账生命周期（待处理/系统跳过废弃与防重）、关闭任务重开、补建物化与表态推进。
 * Dao/解析器/工厂全 mock，服务内只跑对账状态机。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfEtaskReconcileServiceTest {

    private static final String CYCLE = "cy1";
    private static final String RG = "rg1";
    private static final String EG = "eg1";
    private static final String UNIT = "un1";
    private static final String SH = "sh1";

    @Mock PerfEtaskMapper etaskMapper;
    @Mock PerfCycleWindowMapper windowMapper;
    @Mock PerfResolveFailMapper failMapper;
    @Mock PerfSheetDao sheetDao;
    @Mock PerfRaterResolver resolver;
    @Mock ResolveContextFactory contextFactory;
    @Mock PerfEtaskFactory etaskFactory;
    @Mock PerfRuntimeWriter runtimeWriter;
    @Mock PerfAuditServiceInter auditService;
    @Mock PerfScoreMapper scoreMapper;
    @Mock PerfDynitemMapper dynitemMapper;
    @Mock PerfAttachmentService attachmentService;
    @Mock CycleSchemeAssembler cycleSchemeAssembler;
    //P8-3：对账补建/重开补派事件（字段注入，手工塞 mock）
    @Mock org.farm2.perf.event.PerfEventEmitter eventEmitter;

    private PerfEtaskReconcileService service;
    private ResolveContext ctx;

    @BeforeEach
    void setUp() {
        service = new PerfEtaskReconcileService(etaskMapper, windowMapper, failMapper, sheetDao,
                resolver, contextFactory, etaskFactory, runtimeWriter, auditService,
                scoreMapper, dynitemMapper, attachmentService, cycleSchemeAssembler);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "eventEmitter", eventEmitter);
        //F3-3：对账主体无条件收集附件值槽，mock 默认返 null 会 NPE，显式空集=无附件指标
        when(attachmentService.collectFileValueKeys(any())).thenReturn(java.util.Set.of());
        HrEmpStatusClassifier.Snapshot hrSnapshot = org.mockito.Mockito.mock(HrEmpStatusClassifier.Snapshot.class);
        ctx = new ResolveContext(CYCLE, hrSnapshot, new LinkedHashMap<>(), new LinkedHashMap<>());
        when(contextFactory.create(eq(CYCLE), any())).thenReturn(ctx);
        //工厂打桩：产出带身份字段的任务实体，落库前的装配口径由 PerfEtaskFactory 自身测试负责
        when(etaskFactory.buildTask(any(), any(), any(), any())).thenAnswer(inv -> {
            PerfEtask t = new PerfEtask();
            t.setSheetid(inv.getArgument(1, PerfSheet.class).getId());
            t.setUnitid(inv.getArgument(2, Scheme.Unit.class).getId());
            t.setRaterkey(inv.getArgument(3));
            t.setTstate("1");
            return t;
        });
        when(etaskFactory.buildPlaceholder(any(), any(), any())).thenAnswer(inv -> {
            PerfEtask t = new PerfEtask();
            t.setSheetid(inv.getArgument(1, PerfSheet.class).getId());
            t.setUnitid(inv.getArgument(2, Scheme.Unit.class).getId());
            t.setRaterkey(PerfEtaskFactory.NONE_RATER);
            t.setTstate("3");
            return t;
        });
        //fillNames 生产侧原地填充并返回同列表；mock 须显式 identity 桩，
        //否则 Mockito 对 List 返回类型默认给空列表，插入捕获会失真
        when(etaskFactory.fillNames(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(windowMapper.lockOpenUnitWindows(eq(CYCLE), anyList()))
                .thenReturn(List.of(openWindow(EG)));
        when(sheetDao.listByCycle(CYCLE)).thenReturn(List.of(sheet(SH, "2")));
        //S1：守卫 DELETE 默认全量命中；少删的并发冲突路径单独用例覆写
        when(etaskMapper.deleteByIds(anyList())).thenAnswer(inv -> ((List<?>) inv.getArgument(0)).size());
        //F3-4 N8：重开默认全量命中；人工关闭票被 CLOSESOURCE 过滤的漏返路径单独用例覆写
        when(etaskMapper.reopenByIds(anyList(), any(), any()))
                .thenAnswer(inv -> ((List<?>) inv.getArgument(0)).size());
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfCycle cycle() {
        PerfCycle c = new PerfCycle();
        c.setId(CYCLE);
        c.setState("1");
        return c;
    }

    private Scheme.Unit unit(String id, String evaltype, String anonymous) {
        Scheme.Unit u = new Scheme.Unit();
        u.setId(id);
        u.setGroupId(EG);
        u.setEvaltype(evaltype);
        u.setName("互评单元");
        u.setAnonymous(anonymous);
        u.setFailsafe("1");
        if ("6".equals(evaltype)) {
            u.setEvalref(JSON.toJSONString(Map.of("raterGroupId", RG)));
        }
        return u;
    }

    private ConfSnapshot snapshot(Scheme.Unit... units) {
        ConfSnapshot snap = new ConfSnapshot();
        snap.setUnits(List.of(units));
        return snap;
    }

    private PerfSheet sheet(String id, String sstate) {
        PerfSheet s = new PerfSheet();
        s.setId(id);
        s.setCycleid(CYCLE);
        s.setObjname("张三");
        s.setObjkey("u" + id);
        s.setSstate(sstate);
        s.setState("1");
        return s;
    }

    private PerfCycleWindow openWindow(String groupId) {
        PerfCycleWindow w = new PerfCycleWindow();
        w.setCycleid(CYCLE);
        w.setGroupid(groupId);
        //F2c-2：窗口按单元唯一，锁返回行须带 unitid（与测试单元常量 UNIT 对齐）
        w.setUnitid(UNIT);
        w.setWstate("2");
        return w;
    }

    private PerfEtask etask(String id, String raterKey, String tstate) {
        PerfEtask t = new PerfEtask();
        t.setId(id);
        t.setCycleid(CYCLE);
        t.setSheetid(SH);
        t.setUnitid(UNIT);
        t.setGroupid(EG);
        t.setRaterkey(raterKey);
        t.setRatername("NONE".equals(raterKey) ? PerfEtaskFactory.NONE_RATER_NAME : raterKey + "Name");
        t.setTstate(tstate);
        t.setState("1");
        return t;
    }

    private PerfResolveFail fail(String id, String fstate, String handler) {
        PerfResolveFail f = new PerfResolveFail();
        f.setId(id);
        f.setCycleid(CYCLE);
        f.setSheetid(SH);
        f.setUnitid(UNIT);
        f.setEvaltype("6");
        f.setFailtype("4");
        f.setReason("候选不足");
        f.setFailsafe("1");
        f.setFstate(fstate);
        f.setHandlerkey(handler);
        f.setState("1");
        return f;
    }

    private void stubExisting(PerfEtask... tasks) {
        when(etaskMapper.listByKeys(eq(CYCLE), anyList())).thenReturn(List.of(tasks));
    }

    private void stubFails(PerfResolveFail... fails) {
        when(failMapper.listByKeys(eq(CYCLE), anyList())).thenReturn(List.of(fails));
    }

    private RaterResolveResult build(String... raters) {
        return RaterResolveResult.build(List.of(raters));
    }

    private List<PerfEtask> capturedTasks() {
        ArgumentCaptor<List<PerfEtask>> captor = ArgumentCaptor.forClass(List.class);
        verify(runtimeWriter).insertEtasks(captor.capture(), any());
        return captor.getValue();
    }

    private List<PerfResolveFail> capturedFails() {
        ArgumentCaptor<List<PerfResolveFail>> captor = ArgumentCaptor.forClass(List.class);
        verify(runtimeWriter).insertResolveFails(captor.capture(), any());
        return captor.getValue();
    }

    private ReconcileSummary runRaterGroup(RaterResolveResult rr) {
        when(resolver.resolve(any(), any(), any())).thenReturn(rr);
        return service.reconcileRaterGroup(cycle(), snapshot(unit(UNIT, "6", "0")),
                RG, List.of(SH), "admin");
    }

    /*--------------------------------- 入口闸 ---------------------------------*/

    @Test
    void no_open_window_skips_everything() {
        when(windowMapper.lockOpenUnitWindows(eq(CYCLE), anyList())).thenReturn(List.of());

        ReconcileSummary summary = runRaterGroup(build("u1"));

        assertTrue(summary.isEmpty());
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
        verify(etaskMapper, never()).deleteByIds(anyList());
    }

    @Test
    void no_ref_unit_returns_empty() {
        ReconcileSummary summary = service.reconcileRaterGroup(cycle(), snapshot(),
                RG, List.of(SH), "admin");

        assertTrue(summary.isEmpty());
        verify(windowMapper, never()).lockOpenUnitWindows(any(), anyList());
    }

    /*--------------------------------- BUILD ---------------------------------*/

    @Test
    void build_adds_missing_tasks() {
        stubExisting();
        ReconcileSummary summary = runRaterGroup(build("u1", "u2"));

        assertEquals(2, summary.getAdded());
        List<PerfEtask> inserted = capturedTasks();
        assertEquals(2, inserted.size());
        assertEquals("1", inserted.get(0).getTstate());
        //P8-3：补建任务发补派事件，source=RECONCILE，名单含两个新评价人
        verify(eventEmitter).emitWindowSupplement(any(), any(), any(),
                org.mockito.ArgumentMatchers.any(), anyList(),
                eq(org.farm2.perf.event.PerfEventEmitter.SOURCE_RECONCILE));
    }

    @Test
    void build_keeps_existing_pending_task_idempotent() {
        stubExisting(etask("t1", "u1", "1"));

        ReconcileSummary summary = runRaterGroup(build("u1", "u2"));

        assertEquals(1, summary.getAdded());
        assertEquals("u2", capturedTasks().get(0).getRaterkey());
        verify(etaskMapper, never()).deleteByIds(anyList());
    }

    @Test
    void build_removes_unwanted_pending_task() {
        stubExisting(etask("t1", "u1", "1"));

        ReconcileSummary summary = runRaterGroup(build("u2"));

        assertEquals(1, summary.getRemoved());
        verify(etaskMapper).deleteByIds(List.of("t1"));
        //二轮中4：撤任务同事务清草稿票，etask 删除后保守清动态行
        verify(scoreMapper).deleteDraftByTask(SH, UNIT, "u1");
        verify(dynitemMapper).deleteOwnerDraftWhenNoTask(CYCLE, SH, EG, "u1");
    }

    @Test
    void build_removes_pending_task_with_attachment_keys_cancelsRegistrations() {
        //F3-3 审查 N2：有附件值槽时，撤任务必须先 cancelByRows 注销归属再删草稿（防孤儿注册）
        stubExisting(etask("t1", "u1", "1"));
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(new Scheme());
        when(attachmentService.collectFileValueKeys(any())).thenReturn(Set.of("v001"));
        PerfScore draft = new PerfScore();
        draft.setId("sc1");
        when(scoreMapper.listDraftByTask(SH, UNIT, "u1")).thenReturn(List.of(draft));

        ReconcileSummary summary = runRaterGroup(build("u2"));

        assertEquals(1, summary.getRemoved());
        verify(attachmentService).cancelByRows(eq(List.of(draft)), eq(Set.of("v001")));
        verify(scoreMapper).deleteDraftByTask(SH, UNIT, "u1");
        verify(etaskMapper).deleteByIds(List.of("t1"));
    }

    @Test
    void build_deleteGuardHitsFewerRows_rollsBackOnConcurrentSubmit() {
        stubExisting(etask("t1", "u1", "1"));
        //S1：快照后任务并发提交，TSTATE IN('1','3') 守卫使 DELETE 少删→整笔回滚，不做后续清理与审计
        when(etaskMapper.deleteByIds(anyList())).thenReturn(0);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> runRaterGroup(build("u2")));
        assertTrue(ex.getMessage().contains("状态在名单处理期间发生变化"));
        verify(dynitemMapper, never()).deleteOwnerDraftWhenNoTask(any(), any(), any(), any());
        verify(auditService, never()).append(any(), any(), any(), any(), any(), any());
    }

    @Test
    void build_submitted_task_conflict_rolls_back_with_name() {
        stubExisting(etask("t1", "u1", "2"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> runRaterGroup(build("u2")));
        assertTrue(ex.getMessage().contains("u1Name"));
        assertTrue(ex.getMessage().contains("共 1 处"));
        //冲突在落库前统一抛出：本事务所有写动作不发生
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
        verify(etaskMapper, never()).deleteByIds(anyList());
    }

    @Test
    void anonymous_conflict_hides_real_name() {
        when(resolver.resolve(any(), any(), any()))
                .thenReturn(build("u2"));
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etask("t1", "u1", "2")));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reconcileRaterGroup(cycle(), snapshot(unit(UNIT, "6", "1")),
                        RG, List.of(SH), "admin"));
        assertTrue(ex.getMessage().contains("匿名评价人"));
        assertTrue(!ex.getMessage().contains("u1Name"));
    }

    @Test
    void build_replaces_none_placeholder() {
        stubExisting(etask("tp", PerfEtaskFactory.NONE_RATER, "3"));

        ReconcileSummary summary = runRaterGroup(build("u1"));

        assertEquals(1, summary.getAdded());
        assertEquals(1, summary.getPlaceholderRemoved());
        verify(etaskMapper).deleteByIds(List.of("tp"));
        assertEquals("u1", capturedTasks().get(0).getRaterkey());
    }

    @Test
    void build_discards_pending_and_auto_skipped_fails() {
        stubExisting();
        stubFails(fail("f1", "1", "NONE"), fail("f2", "3", "SYSTEM"));

        runRaterGroup(build("u1"));

        verify(failMapper).discardPendingByKeys(anyList(), any(), eq("SYSTEM"));
        verify(failMapper).discardAutoSkippedByKeys(anyList(), any(), eq("SYSTEM"));
    }

    @Test
    void tstate4_closed_task_reopens_when_still_wanted() {
        stubExisting(etask("t1", "u1", "4"));

        ReconcileSummary summary = runRaterGroup(build("u1"));

        assertEquals(1, summary.getReopened());
        verify(etaskMapper).reopenByIds(eq(List.of("t1")), any(), eq("admin"));
        verify(etaskMapper, never()).deleteByIds(anyList());
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
    }

    @Test
    void tstate4_manualClosedTask_notAutoReopened_namedRollback() {
        stubExisting(etask("t1", "u1", "4"));
        //F3-4 N8：人工关闭票（CLOSESOURCE=2）被 SQL 过滤，分批累加返行数 0≠入参 1，点名整笔回滚
        when(etaskMapper.reopenByIds(anyList(), any(), any())).thenReturn(0);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> runRaterGroup(build("u1")));
        assertTrue(ex.getMessage().contains("人工关闭任务未自动恢复"));
        verify(etaskMapper, never()).deleteByIds(anyList());
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
        verify(auditService, never()).append(any(), any(), any(), any(), any(), any());
    }

    /*--------------------------------- SKIP ---------------------------------*/

    @Test
    void skip_removes_real_task_adds_placeholder_and_system_fail() {
        stubExisting(etask("t1", "u1", "1"));
        stubFails();
        RaterResolveResult skip = RaterResolveResult.failed(
                RaterResolveResult.Action.SKIP, "4", "候选不足");

        ReconcileSummary summary = runRaterGroup(skip);

        assertEquals(1, summary.getRemoved());
        assertEquals(1, summary.getPlaceholderAdded());
        assertEquals(1, summary.getFailAdded());
        verify(etaskMapper).deleteByIds(List.of("t1"));
        PerfEtask placeholder = capturedTasks().get(0);
        assertEquals(PerfEtaskFactory.NONE_RATER, placeholder.getRaterkey());
        PerfResolveFail f = capturedFails().get(0);
        assertEquals("3", f.getFstate());
        assertEquals("SYSTEM", f.getHandlerkey());
    }

    @Test
    void skip_idempotent_when_placeholder_and_system_fail_exist() {
        stubExisting(etask("tp", PerfEtaskFactory.NONE_RATER, "3"));
        stubFails(fail("f1", "3", "SYSTEM"));

        ReconcileSummary summary = runRaterGroup(RaterResolveResult.failed(
                RaterResolveResult.Action.SKIP, "4", "候选不足"));

        assertTrue(summary.isEmpty());
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
        verify(runtimeWriter, never()).insertResolveFails(anyList(), any());
    }

    @Test
    void skip_conflicts_on_submitted_task() {
        stubExisting(etask("t1", "u1", "2"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> runRaterGroup(RaterResolveResult.failed(
                        RaterResolveResult.Action.SKIP, "4", "候选不足")));
        assertTrue(ex.getMessage().contains("u1Name"));
    }

    /*--------------------------------- MANUAL ---------------------------------*/

    @Test
    void manual_removes_task_and_registers_pending_fail() {
        stubExisting(etask("t1", "u1", "1"));
        stubFails();

        ReconcileSummary summary = runRaterGroup(RaterResolveResult.failed(
                RaterResolveResult.Action.MANUAL, "4", "候选不足"));

        assertEquals(1, summary.getRemoved());
        assertEquals(1, summary.getFailAdded());
        PerfResolveFail f = capturedFails().get(0);
        assertEquals("1", f.getFstate());
        //转人工待处理：HANDLERKEY 必须显式落 NONE（batchInsertWithHandler 显式插该列，null 撞真机 NOT NULL）
        assertEquals("NONE", f.getHandlerkey());
        assertNull(f.getHandletime());
    }

    @Test
    void manual_keeps_existing_pending_fail_no_duplicate() {
        stubExisting();
        stubFails(fail("f1", "1", "NONE"));

        ReconcileSummary summary = runRaterGroup(RaterResolveResult.failed(
                RaterResolveResult.Action.MANUAL, "4", "候选不足"));

        assertEquals(0, summary.getFailAdded());
        verify(runtimeWriter, never()).insertResolveFails(anyList(), any());
    }

    @Test
    void manual_discards_auto_skipped_fail() {
        stubExisting(etask("tp", PerfEtaskFactory.NONE_RATER, "3"));
        stubFails(fail("f1", "3", "SYSTEM"));

        ReconcileSummary summary = runRaterGroup(RaterResolveResult.failed(
                RaterResolveResult.Action.MANUAL, "4", "候选不足"));

        assertEquals(1, summary.getPlaceholderRemoved());
        verify(failMapper).discardAutoSkippedByKeys(anyList(), any(), eq("SYSTEM"));
    }

    /*--------------------------------- 冲突收集/EXTRACT/补建 ---------------------------------*/

    @Test
    void conflicts_collected_across_units_in_one_exception() {
        //两个 6 型单元引用同组，各有一张已交任务将被撤离
        Scheme.Unit u1 = unit("un1", "6", "0");
        Scheme.Unit u2 = unit("un2", "6", "0");
        //F2c-2：两个单元都须处于开窗中（WSTATE=2）才进入对账，锁返回两行单元窗
        PerfCycleWindow win1 = new PerfCycleWindow();
        win1.setCycleid(CYCLE);
        win1.setUnitid("un1");
        win1.setGroupid(EG);
        win1.setWstate("2");
        PerfCycleWindow win2 = new PerfCycleWindow();
        win2.setCycleid(CYCLE);
        win2.setUnitid("un2");
        win2.setGroupid(EG);
        win2.setWstate("2");
        when(windowMapper.lockOpenUnitWindows(eq(CYCLE), anyList())).thenReturn(List.of(win1, win2));
        PerfEtask t1 = etask("t1", "u1", "2");
        t1.setUnitid("un1");
        PerfEtask t2 = etask("t2", "u2", "2");
        t2.setUnitid("un2");
        when(etaskMapper.listByKeys(eq(CYCLE), anyList())).thenReturn(List.of(t1, t2));
        when(resolver.resolve(any(), any(), any())).thenReturn(build("other"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.reconcileRaterGroup(cycle(), snapshot(u1, u2),
                        RG, List.of(SH), "admin"));
        assertTrue(ex.getMessage().contains("共 2 处"));
    }

    @Test
    void extract_is_no_op() {
        stubExisting();
        ReconcileSummary summary = runRaterGroup(RaterResolveResult.extract());

        assertTrue(summary.isEmpty());
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
        verify(etaskMapper, never()).deleteByIds(anyList());
    }

    @Test
    void materialize_new_sheets_builds_tasks_and_advances_sheet_state() {
        Scheme.Unit u = unit(UNIT, "1", "0");
        when(etaskMapper.listByKeys(eq(CYCLE), anyList())).thenReturn(List.of());
        when(failMapper.listByKeys(eq(CYCLE), anyList())).thenReturn(List.of());
        when(resolver.resolve(any(), any(), any())).thenReturn(build("u1"));
        PerfSheet newSheet = sheet("shNew", "2");
        when(sheetDao.listByCycle(CYCLE)).thenReturn(List.of(newSheet));

        ReconcileSummary summary = service.materializeForNewSheets(
                cycle(), snapshot(u), List.of(newSheet), "admin");

        assertEquals(1, summary.getAdded());
        assertEquals(1, capturedTasks().size());
        verify(sheetDao).advanceToPendingEval(eq(List.of("shNew")), any());
    }

    @Test
    void materialize_covers_nine_state_sheet_without_filtering() {
        Scheme.Unit u = unit(UNIT, "1", "0");
        when(etaskMapper.listByKeys(eq(CYCLE), anyList())).thenReturn(List.of());
        when(failMapper.listByKeys(eq(CYCLE), anyList())).thenReturn(List.of());
        when(resolver.resolve(any(), any(), any())).thenReturn(build("u1"));
        PerfSheet exemptSheet = sheet("shNew", "9");
        when(sheetDao.listByCycle(CYCLE)).thenReturn(List.of(exemptSheet));

        ReconcileSummary summary = service.materializeForNewSheets(
                cycle(), snapshot(u), List.of(exemptSheet), "admin");

        //SSTATE=9 特殊处理表照常物化，不按表态过滤
        assertEquals(1, summary.getAdded());
        //推进 SQL 自身只推 2 态，服务层仍传 id（9 态在 SQL 侧 0 行生效）
        verify(sheetDao).advanceToPendingEval(eq(List.of("shNew")), any());
    }
}
