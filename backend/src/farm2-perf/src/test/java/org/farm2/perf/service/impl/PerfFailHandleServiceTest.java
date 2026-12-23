package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfResolveFailDao;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.cycle.PerfFailHandleResult;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F2a-3 失败台账人工处置矩阵：指派（首次/追加/幂等/关闭任务重开/账号闸/状态门禁）、
 * 人工跳过（撤真人补占位/已交硬拦/占位幂等）、恢复（人工行/系统行硬拒/状态门禁）。
 * Dao/工厂全 mock，ConfSnapshotParser 用真实实例（仅 JSON 反序列化，无外部依赖）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfFailHandleServiceTest {

    private static final String CYCLE = "cy1";
    private static final String EG = "eg1";
    private static final String UNIT = "un1";
    private static final String SH = "sh1";
    private static final String FAIL = "f1";

    @Mock PerfResolveFailDao failDao;
    @Mock PerfResolveFailMapper failMapper;
    @Mock PerfCycleDao cycleDao;
    @Mock PerfCycleWindowMapper windowMapper;
    @Mock PerfEtaskMapper etaskMapper;
    @Mock PerfSheetDao sheetDao;
    @Mock PerfScopeMapper scopeMapper;
    @Mock PerfRuntimeWriter runtimeWriter;
    @Mock PerfAuditServiceInter auditService;
    @Mock PerfScoreMapper scoreMapper;
    @Mock PerfAttachmentService attachmentService;
    @Mock CycleSchemeAssembler cycleSchemeAssembler;
    @Mock PerfGroupDao groupDao;
    //P8-3：台账指派补派事件（字段注入，手工塞 mock）
    @Mock org.farm2.perf.event.PerfEventEmitter eventEmitter;

    private PerfEtaskFactory etaskFactory;
    private PerfFailHandleService service;

    @BeforeEach
    void setUp() {
        etaskFactory = org.mockito.Mockito.mock(PerfEtaskFactory.class);
        service = new PerfFailHandleService(failDao, failMapper, cycleDao, windowMapper, etaskMapper,
                sheetDao, scopeMapper, etaskFactory, runtimeWriter, new ConfSnapshotParser(), auditService,
                scoreMapper, attachmentService, cycleSchemeAssembler, groupDao);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "eventEmitter", eventEmitter);

        when(cycleDao.findById(CYCLE)).thenReturn(cycle("4"));
        when(cycleDao.lockById(anyString())).thenAnswer(inv -> cycleDao.findById(inv.getArgument(0)));
        when(windowMapper.findOpenWindow(eq(CYCLE), eq(UNIT))).thenReturn(new PerfCycleWindow());
        when(sheetDao.findById(SH)).thenReturn(sheet());
        when(failDao.findById(FAIL)).thenReturn(failRow("1", "NONE"));
        when(scopeMapper.filterEnabledLoginnames(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(etaskFactory.loadNameMap(any())).thenReturn(java.util.Map.of("u1", "甲一"));

        //工厂打桩：产出带身份字段的任务实体（落库口径由 PerfEtaskFactory 自身测试负责）
        when(etaskFactory.buildTask(anyString(), any(), any(), anyString())).thenAnswer(inv -> {
            PerfEtask t = new PerfEtask();
            t.setSheetid(inv.getArgument(1, PerfSheet.class).getId());
            t.setUnitid(inv.getArgument(2, Scheme.Unit.class).getId());
            t.setRaterkey(inv.getArgument(3));
            t.setTstate("1");
            return t;
        });
        when(etaskFactory.buildPlaceholder(anyString(), any(), any())).thenAnswer(inv -> {
            PerfEtask t = new PerfEtask();
            t.setSheetid(inv.getArgument(1, PerfSheet.class).getId());
            t.setUnitid(inv.getArgument(2, Scheme.Unit.class).getId());
            t.setRaterkey(PerfEtaskFactory.NONE_RATER);
            t.setTstate("3");
            return t;
        });
        when(etaskFactory.fillNames(anyList())).thenAnswer(inv -> inv.getArgument(0));

        //期望态 UPDATE 默认成功（0 行冲突路径单独用例覆写）
        when(failMapper.assignFirst(anyString(), anyString(), anyString(), anyString(), anyString())).thenReturn(1);
        when(failMapper.assignMore(anyString(), anyString(), anyString())).thenReturn(1);
        when(failMapper.manualSkip(anyString(), anyString(), anyString())).thenReturn(1);
        when(failMapper.reviveManualSkip(anyString(), anyString(), anyString())).thenReturn(1);
        when(sheetDao.advanceToPendingEval(anyList(), anyString())).thenReturn(1);
        when(etaskMapper.listByKeys(eq(CYCLE), anyList())).thenReturn(new ArrayList<>());
        //S1：守卫 DELETE 默认全量命中；少删的并发冲突路径单独用例覆写
        when(etaskMapper.deleteByIds(anyList())).thenAnswer(inv -> ((List<?>) inv.getArgument(0)).size());
        //F3-4 N8：重开默认全量命中；人工关闭票被 CLOSESOURCE 过滤的漏返路径单独用例覆写
        when(etaskMapper.reopenByIds(anyList(), anyString(), anyString()))
                .thenAnswer(inv -> ((List<?>) inv.getArgument(0)).size());
    }

    /*--------------------------------- 指派 ---------------------------------*/

    @Test
    void assign_pending_builds_real_tasks_and_moves_fstate_to_2() {
        PerfFailHandleResult r = service.assign(FAIL, List.of("u1", "u2"));

        assertEquals("2", r.getFstate());
        assertEquals(2, r.getEtaskAdded());
        assertEquals(1, r.getSheetsAdvanced());
        ArgumentCaptor<List<PerfEtask>> cap = ArgumentCaptor.forClass(List.class);
        verify(runtimeWriter).insertEtasks(cap.capture(), any());
        assertEquals(2, cap.getValue().size());
        verify(failMapper).assignFirst(eq(FAIL), eq("u1"), eq("甲一"), anyString(), anyString());
        verify(auditService).append(eq("CYCLE"), eq(CYCLE), eq("FAIL_ASSIGN"), any(), any(), any());
        //P8-3：成功指派发补派事件，名单=本次指派人，source=FAIL_ASSIGN
        verify(eventEmitter).emitWindowSupplement(any(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), eq(List.of("u1", "u2")),
                eq(org.farm2.perf.event.PerfEventEmitter.SOURCE_FAIL_ASSIGN));
    }

    @Test
    void assign_is_idempotent_for_existing_pending_task_and_dedupes_input() {
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etask("t1", "u1", "1")));

        PerfFailHandleResult r = service.assign(FAIL, List.of("u1", "u1", " u2 "));

        assertEquals(1, r.getEtaskAdded()); //u1 已存在待评，只补 u2；入参去重 trim
        verify(etaskMapper, never()).reopenByIds(anyList(), anyString(), anyString());
    }

    @Test
    void assign_reopens_closed_task_instead_of_inserting_to_avoid_uk_collision() {
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etask("t1", "u1", "4")));

        PerfFailHandleResult r = service.assign(FAIL, List.of("u1"));

        assertEquals(0, r.getEtaskAdded());
        assertEquals(1, r.getEtaskReopened());
        verify(etaskMapper).reopenByIds(eq(List.of("t1")), anyString(), anyString());
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
    }

    @Test
    void assign_manualClosedTaskNotAutoReopened_namedRollback() {
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etask("t1", "u1", "4")));
        //F3-4 N8：CLOSESOURCE=2 被 SQL 过滤返 0，台账指派点名整笔回滚，不写假成功结果
        when(etaskMapper.reopenByIds(anyList(), anyString(), anyString())).thenReturn(0);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assign(FAIL, List.of("u1")));
        assertTrue(ex.getMessage().contains("人工关闭任务未自动恢复"));
        verify(failMapper, never()).assignFirst(anyString(), anyString(), anyString(),
                anyString(), anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(),
                any(), any(), any());
    }

    @Test
    void assign_second_time_uses_assignMore_and_keeps_first_assignee() {
        when(failDao.findById(FAIL)).thenReturn(failRow("2", "admin"));

        PerfFailHandleResult r = service.assign(FAIL, List.of("u2"));

        assertEquals("2", r.getFstate());
        verify(failMapper).assignMore(eq(FAIL), anyString(), anyString());
        verify(failMapper, never()).assignFirst(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void assign_rejects_unknown_or_disabled_account() {
        when(scopeMapper.filterEnabledLoginnames(anyList())).thenReturn(List.of("u1"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assign(FAIL, List.of("u1", "ghost")));
        assertTrue(ex.getMessage().contains("ghost"));
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
    }

    @Test
    void assign_rejects_when_group_window_not_open() {
        when(windowMapper.findOpenWindow(eq(CYCLE), eq(UNIT))).thenReturn(null);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assign(FAIL, List.of("u1")));
        assertTrue(ex.getMessage().contains("开窗中"));
        verify(failMapper, never()).assignFirst(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void assign_rejects_skipped_and_discarded_fail() {
        when(failDao.findById(FAIL)).thenReturn(failRow("3", "admin"));
        assertThrows(RuntimeException.class, () -> service.assign(FAIL, List.of("u1")));

        when(failDao.findById(FAIL)).thenReturn(failRow("4", "admin"));
        assertThrows(RuntimeException.class, () -> service.assign(FAIL, List.of("u1")));
    }

    @Test
    void assign_with_empty_rater_keys_is_rejected() {
        assertThrows(RuntimeException.class, () -> service.assign(FAIL, List.of(" ", "")));
    }

    @Test
    void assign_conflict_when_update_affects_zero_row() {
        when(failMapper.assignFirst(anyString(), anyString(), anyString(), anyString(), anyString())).thenReturn(0);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.assign(FAIL, List.of("u1")));
        assertTrue(ex.getMessage().contains("并发"));
    }

    /*--------------------------------- 人工跳过 ---------------------------------*/

    @Test
    void skip_removes_pending_real_tasks_and_builds_placeholder() {
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etask("t1", "u1", "1"), etask("t2", "u2", "1")));

        PerfFailHandleResult r = service.skip(FAIL);

        assertEquals("3", r.getFstate());
        assertEquals(2, r.getEtaskRemoved());
        assertEquals(1, r.getPlaceholderAdded());
        verify(etaskMapper).deleteByIds(eq(List.of("t1", "t2")));
        ArgumentCaptor<List<PerfEtask>> cap = ArgumentCaptor.forClass(List.class);
        verify(runtimeWriter).insertEtasks(cap.capture(), any());
        assertEquals(PerfEtaskFactory.NONE_RATER, cap.getValue().get(0).getRaterkey());
        verify(failMapper).manualSkip(eq(FAIL), anyString(), anyString());
        verify(auditService).append(eq("CYCLE"), eq(CYCLE), eq("FAIL_SKIP"), any(), any(), any());
    }

    @Test
    void skip_cancels_attachments_and_deletes_drafts_before_removing_real_task() {
        //F3-3 审查 M1：人工跳过撤真人票，附件注销与草稿清理必须先于 etask 物理删（同 runReconcile 编排）
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etask("t1", "u1", "1")));
        Scheme schemeWithFile = new Scheme();
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(schemeWithFile);
        when(attachmentService.collectFileValueKeys(schemeWithFile)).thenReturn(Set.of("v001"));
        PerfScore draft = new PerfScore();
        draft.setId("sc1");
        when(scoreMapper.listDraftByTask(eq(SH), eq(UNIT), eq("u1"))).thenReturn(List.of(draft));

        service.skip(FAIL);

        verify(attachmentService).cancelByRows(eq(List.of(draft)), eq(Set.of("v001")));
        verify(scoreMapper).deleteDraftByTask(SH, UNIT, "u1");
        verify(etaskMapper).deleteByIds(eq(List.of("t1")));
    }

    @Test
    void skip_is_idempotent_when_placeholder_already_exists() {
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etask("t1", PerfEtaskFactory.NONE_RATER, "3")));

        PerfFailHandleResult r = service.skip(FAIL);

        assertEquals(0, r.getPlaceholderAdded());
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
        verify(etaskMapper, never()).deleteByIds(anyList());
    }

    @Test
    void skip_blocks_when_any_real_task_submitted() {
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etask("t1", "u1", "2")));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.skip(FAIL));
        assertTrue(ex.getMessage().contains("已提交"));
        verify(failMapper, never()).manualSkip(anyString(), anyString(), anyString());
    }

    @Test
    void skip_keeps_closed_task_untouched() {
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etask("t1", "u1", "4")));

        service.skip(FAIL);

        verify(etaskMapper, never()).deleteByIds(anyList()); //关闭任务不删
    }

    @Test
    void skip_deleteGuardHitsFewerRows_rollsBackOnConcurrentSubmit() {
        //S1：快照后任务并发提交，TSTATE 守卫使 DELETE 少删一行→整笔回滚，不插占位/不翻台账
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etask("t1", "u1", "1")));
        when(etaskMapper.deleteByIds(anyList())).thenReturn(0);

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.skip(FAIL));
        assertTrue(ex.getMessage().contains("状态在人工跳过期间发生变化"));
        verify(runtimeWriter, never()).insertEtasks(anyList(), any());
        verify(failMapper, never()).manualSkip(anyString(), anyString(), anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    /*--------------------------------- 恢复 ---------------------------------*/

    @Test
    void revive_manual_skip_removes_placeholder_and_resets_to_pending() {
        when(failDao.findById(FAIL)).thenReturn(failRow("3", "admin"));
        when(etaskMapper.listByKeys(eq(CYCLE), anyList()))
                .thenReturn(List.of(etask("t1", PerfEtaskFactory.NONE_RATER, "3")));

        PerfFailHandleResult r = service.revive(FAIL);

        assertEquals("1", r.getFstate());
        assertEquals(1, r.getEtaskRemoved());
        verify(etaskMapper).deleteByIds(eq(List.of("t1")));
        verify(failMapper).reviveManualSkip(eq(FAIL), anyString(), anyString());
        verify(auditService).append(eq("CYCLE"), eq(CYCLE), eq("FAIL_REVIVE"), any(), any(), any());
    }

    @Test
    void revive_rejects_system_auto_skipped_row() {
        when(failDao.findById(FAIL)).thenReturn(failRow("3", PerfEtaskReconcileService.SYSTEM_HANDLER));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.revive(FAIL));
        assertTrue(ex.getMessage().contains("系统自动跳过"));
        verify(failMapper, never()).reviveManualSkip(anyString(), anyString(), anyString());
    }

    @Test
    void revive_rejects_pending_and_assigned_rows() {
        when(failDao.findById(FAIL)).thenReturn(failRow("1", "NONE"));
        assertThrows(RuntimeException.class, () -> service.revive(FAIL));

        when(failDao.findById(FAIL)).thenReturn(failRow("2", "admin"));
        assertThrows(RuntimeException.class, () -> service.revive(FAIL));
    }

    @Test
    void all_actions_reject_stopped_cycle() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle("8"));
        assertThrows(RuntimeException.class, () -> service.assign(FAIL, List.of("u1")));
        assertThrows(RuntimeException.class, () -> service.skip(FAIL));

        when(failDao.findById(FAIL)).thenReturn(failRow("3", "admin"));
        assertThrows(RuntimeException.class, () -> service.revive(FAIL));
    }

    /*--------------------------------- F7-S3 刀6 共评组门禁（L3 收口） ---------------------------------*/

    @Test
    void sharedGroupLedger_allThreeEntriesRejectBeforeAnyWrite() {
        //4 型台账行：指派/跳过/恢复三入口 fail-closed 硬拦，闸门先于状态闸与一切写操作
        PerfGroup shared = new PerfGroup();
        shared.setId(EG);
        shared.setGrouptype("4");
        when(groupDao.findById(EG)).thenReturn(shared);

        RuntimeException e1 = assertThrows(RuntimeException.class,
                () -> service.assign(FAIL, List.of("u1")));
        assertTrue(e1.getMessage().contains("共评组"));
        RuntimeException e2 = assertThrows(RuntimeException.class, () -> service.skip(FAIL));
        assertTrue(e2.getMessage().contains("共评组"));
        //默认 failRow 为待处理 1 态，本会被 revive 状态闸拦；共评闸在前，先抛共评异常即证明位置
        RuntimeException e3 = assertThrows(RuntimeException.class, () -> service.revive(FAIL));
        assertTrue(e3.getMessage().contains("共评组"));

        //拦在最早：任务行、台账 UPDATE、审计一律不触发
        verify(etaskMapper, never()).deleteByIds(anyList());
        verify(failMapper, never()).assignFirst(anyString(), anyString(), anyString(), anyString(), anyString());
        verify(failMapper, never()).manualSkip(anyString(), anyString(), anyString());
        verify(failMapper, never()).reviveManualSkip(anyString(), anyString(), anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void envGroupLedger_notBlockedBySharedGuard() {
        //环评组（2 型）显式不被共评闸误伤，指派 happy path 照常推进
        PerfGroup env = new PerfGroup();
        env.setId(EG);
        env.setGrouptype("2");
        when(groupDao.findById(EG)).thenReturn(env);

        PerfFailHandleResult r = service.assign(FAIL, List.of("u1"));

        assertEquals("2", r.getFstate());
        verify(failMapper).assignFirst(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void missingGroupLedger_failsOpenToLegacyBehavior() {
        //组已注销查不到（null）：无法证明是 4 型，保持历史行为放行，不误伤存量台账
        when(groupDao.findById(EG)).thenReturn(null);

        PerfFailHandleResult r = service.assign(FAIL, List.of("u1"));

        assertEquals("2", r.getFstate());
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfCycle cycle(String cstate) {
        PerfCycle c = new PerfCycle();
        c.setId(CYCLE);
        c.setState("1");
        c.setCstate(cstate);
        ConfSnapshot snapshot = new ConfSnapshot();
        Scheme.Unit u = new Scheme.Unit();
        u.setId(UNIT);
        u.setGroupId(EG);
        u.setEvaltype("2");
        u.setName("直属上级评价");
        snapshot.setUnits(List.of(u));
        c.setConfjson(JSON.toJSONString(snapshot));
        return c;
    }

    private PerfSheet sheet() {
        PerfSheet s = new PerfSheet();
        s.setId(SH);
        s.setState("1");
        s.setCycleid(CYCLE);
        s.setObjname("张三丰");
        return s;
    }

    private PerfResolveFail failRow(String fstate, String handler) {
        PerfResolveFail f = new PerfResolveFail();
        f.setId(FAIL);
        f.setState("1");
        f.setCycleid(CYCLE);
        f.setSheetid(SH);
        f.setGroupid(EG);
        f.setUnitid(UNIT);
        f.setEvaltype("2");
        f.setFailtype("1");
        f.setFstate(fstate);
        f.setHandlerkey(handler);
        return f;
    }

    private PerfEtask etask(String id, String raterKey, String tstate) {
        PerfEtask t = new PerfEtask();
        t.setId(id);
        t.setCycleid(CYCLE);
        t.setSheetid(SH);
        t.setUnitid(UNIT);
        t.setRaterkey(raterKey);
        t.setRatername(raterKey);
        t.setTstate(tstate);
        return t;
    }
}
