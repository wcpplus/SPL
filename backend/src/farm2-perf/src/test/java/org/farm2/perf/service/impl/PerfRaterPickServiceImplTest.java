package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfRaterListDao;
import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfRaterList;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.domain.PersonProfile;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.rater.RaterAvoidDto;
import org.farm2.perf.dto.rater.RaterMatch;
import org.farm2.perf.dto.rater.RaterPickResult;
import org.farm2.perf.dto.rater.RaterStateDto;
import org.farm2.perf.dto.rater.RaterTemplateDto;
import org.farm2.perf.dto.rater.RaterTemplateResult;
import org.farm2.perf.dto.rater.ReconcileSummary;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.tools.db.DataResult;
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
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F2b-1 圈定工作台状态机矩阵：名单三态状态机、两档模式纪律（PICKMODE 1/2）、
 * 系统未中签只读、冻结闸、模板覆盖对齐（圈入/移出/回避跳过）、账号状态 X 与当页富化。
 * Dao/HR 分类器全 mock，服务内快照走真实 CONFJSON 序列化。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfRaterPickServiceImplTest {

    private static final String CYCLE = "cy1";
    private static final String GROUP = "rg1";
    private static final String EVAL_GROUP = "eg1";
    private static final String SHEET_A = "shA";
    private static final String SHEET_B = "shB";

    @Mock PerfRaterListDao raterListDao;
    @Mock PerfCycleDao cycleDao;
    @Mock PerfCycleWindowMapper windowMapper;
    @Mock PerfSheetDao sheetDao;
    @Mock PerfScopeMapper scopeMapper;
    @Mock PerfAuditServiceInter auditService;
    @Mock PerfEtaskReconcileService etaskReconcileService;

    private HrEmpStatusClassifier hrClassifier;
    private HrEmpStatusClassifier.Snapshot hrSnapshot;
    private PerfRaterPickServiceImpl service;

    @BeforeEach
    void setUp() {
        hrClassifier = mock(HrEmpStatusClassifier.class);
        hrSnapshot = mock(HrEmpStatusClassifier.Snapshot.class);
        when(hrClassifier.load()).thenReturn(hrSnapshot);
        //u4 不在启用全集=停用/异常账号（X 档）
        when(hrSnapshot.universe()).thenReturn(Set.of("u1", "u2", "u3"));
        when(hrSnapshot.statusCodes()).thenReturn(Map.of("u1", "2", "u2", "1", "u3", "3"));
        //F2b-2：对账服务默认空摘要，挂载行为由专门用例验证
        when(etaskReconcileService.reconcileRaterGroup(any(), any(), any(), anyList(), any()))
                .thenReturn(new ReconcileSummary());
        service = new PerfRaterPickServiceImpl(raterListDao, cycleDao, windowMapper, sheetDao,
                scopeMapper, hrClassifier, auditService, etaskReconcileService);
        when(cycleDao.lockById(any())).thenAnswer(inv -> cycleDao.findById(inv.getArgument(0)));
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfCycle cycle(String cstate, String pickMode) {
        ConfSnapshot snap = new ConfSnapshot();
        ConfSnapshot.RaterGroup rg = new ConfSnapshot.RaterGroup();
        rg.setId(GROUP);
        rg.setName("研发互评");
        rg.setPickMode(pickMode);
        rg.setRaterCount(pickMode.equals("2") ? null : 2);
        rg.setMinVotes(1);
        snap.setRaterGroups(List.of(rg));
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("unit1");
        unit.setGroupId(EVAL_GROUP);
        unit.setEvaltype("6");
        unit.setEvalref(JSON.toJSONString(Map.of("raterGroupId", GROUP)));
        snap.setUnits(List.of(unit));
        Scheme.Group g = new Scheme.Group();
        g.setId(EVAL_GROUP);
        g.setName("本职互评");
        g.setGrouptype("2");
        snap.setGroups(List.of(g));

        PerfCycle cycle = new PerfCycle();
        cycle.setId(CYCLE);
        cycle.setState("1");
        cycle.setCstate(cstate);
        cycle.setConfjson(JSON.toJSONString(snap));
        return cycle;
    }

    private PerfRaterList row(String id, String sheetId, String key, String lstate, String auditKey) {
        PerfRaterList r = new PerfRaterList();
        r.setId(id);
        r.setCycleid(CYCLE);
        r.setRatergroupid(GROUP);
        r.setSheetid(sheetId);
        r.setCandidatekey(key);
        r.setCandname(key + "Name");
        r.setState("1");
        r.setLstate(lstate);
        r.setAuditkey(auditKey);
        return r;
    }

    private void stubCycle(String cstate, String pickMode) {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(cstate, pickMode));
    }

    private void stubGroupRows(List<PerfRaterList> rows) {
        when(raterListDao.listByCycleGroup(CYCLE, GROUP)).thenReturn(rows);
    }

    private PerfCycleWindow window(String wstate) {
        PerfCycleWindow w = new PerfCycleWindow();
        w.setCycleid(CYCLE);
        //F2c-2：窗口按单元唯一，unitid 与快照 6 型单元 unit1 对齐；groupid 为冗余列
        w.setUnitid("unit1");
        w.setGroupid(EVAL_GROUP);
        w.setWstate(wstate);
        return w;
    }

    private RaterStateDto pickDto(String target, List<String> ids) {
        RaterStateDto dto = new RaterStateDto();
        dto.setCycleid(CYCLE);
        dto.setRatergroupid(GROUP);
        dto.setTarget(target);
        dto.setMode("ids");
        dto.setIds(ids);
        return dto;
    }

    /*--------------------------------- 圈入/取消（状态机） ---------------------------------*/

    @Test
    void pick_happy_path_candidate_to_selected() {
        stubCycle("3", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        PerfRaterList r1 = row("r1", SHEET_A, "u1", "1", "NONE");
        stubGroupRows(List.of(r1));

        RaterPickResult result = service.changeState(pickDto("2", List.of("r1")));

        assertEquals(1, result.getChanged());
        verify(raterListDao).updateStateByIds(eq(List.of("r1")), eq("2"), isNull(), eq("NONE"), any());
        verify(auditService).append(eq("SHEET"), eq(SHEET_A), eq("RATER_PICK"), any(), any(), any());
    }

    @Test
    void pick_rejects_avoided_row_need_revoke_first() {
        stubCycle("3", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "3", "someone")));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.changeState(pickDto("2", List.of("r1"))));
        assertTrue(ex.getMessage().contains("撤销回避"));
        verify(raterListDao, never()).updateStateByIds(anyList(), any(), any(), any(), any());
    }

    @Test
    void pick_denied_in_direct_mode() {
        stubCycle("3", "1");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "1", "NONE")));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.changeState(pickDto("2", List.of("r1"))));
        assertTrue(ex.getMessage().contains("不支持人工圈入"));
        verify(raterListDao, never()).updateStateByIds(anyList(), any(), any(), any(), any());
    }

    @Test
    void unpick_selected_back_to_candidate() {
        stubCycle("3", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "2", "someone")));

        RaterPickResult result = service.changeState(pickDto("1", List.of("r1")));

        assertEquals(1, result.getChanged());
        verify(raterListDao).updateStateByIds(eq(List.of("r1")), eq("1"), isNull(), eq("NONE"), any());
    }

    @Test
    void revoke_manual_avoid_back_to_candidate() {
        stubCycle("3", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "3", "someone")));

        RaterPickResult result = service.changeState(pickDto("1", List.of("r1")));

        assertEquals(1, result.getChanged());
        verify(raterListDao).updateStateByIds(eq(List.of("r1")), eq("1"), isNull(), eq("NONE"), any());
    }

    @Test
    void system_undrawn_row_is_readonly() {
        stubCycle("3", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "3", "NONE")));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.changeState(pickDto("1", List.of("r1"))));
        assertTrue(ex.getMessage().contains("只读"));
    }

    @Test
    void direct_mode_cannot_cancel_system_drawn() {
        stubCycle("3", "1");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "2", "NONE")));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.changeState(pickDto("1", List.of("r1"))));
        assertTrue(ex.getMessage().contains("中签结果由系统定格"));
    }

    @Test
    void pick_already_selected_is_idempotent_zero_change() {
        stubCycle("3", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "2", "someone")));

        assertEquals(0, service.changeState(pickDto("2", List.of("r1"))).getChanged());
        verify(raterListDao, never()).updateStateByIds(anyList(), any(), any(), any(), any());
    }

    @Test
    void cycle_state_guard_rejects_not_started_and_stopped() {
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "1", "NONE")));
        stubCycle("1", "2");
        assertThrows(RuntimeException.class, () -> service.changeState(pickDto("2", List.of("r1"))));
        stubCycle("8", "2");
        assertThrows(RuntimeException.class, () -> service.changeState(pickDto("2", List.of("r1"))));
    }

    @Test
    void frozen_group_any_referencing_window_closed_rejects() {
        stubCycle("4", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("3")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "1", "NONE")));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.changeState(pickDto("2", List.of("r1"))));
        assertTrue(ex.getMessage().contains("冻结"));
    }

    @Test
    void match_mode_disabled_account_filter() {
        stubCycle("3", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        //u4 不在启用全集=停用/异常；hrstatuses=X 只应命中 u4
        PerfRaterList active = row("r1", SHEET_A, "u1", "1", "NONE");
        PerfRaterList disabled = row("r4", SHEET_A, "u4", "1", "NONE");
        stubGroupRows(List.of(active, disabled));

        RaterStateDto dto = pickDto("2", List.of());
        dto.setMode("match");
        RaterMatch match = new RaterMatch();
        match.setCycleid(CYCLE);
        match.setGroupid(GROUP);
        match.setHrstatuses(List.of("X"));
        dto.setMatch(match);

        RaterPickResult result = service.changeState(dto);
        assertEquals(1, result.getChanged());
        verify(raterListDao).updateStateByIds(eq(List.of("r4")), eq("2"), isNull(), eq("NONE"), any());
    }

    /*--------------------------------- 回避 ---------------------------------*/

    @Test
    void avoid_happy_with_reason() {
        stubCycle("3", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "1", "NONE")));
        RaterAvoidDto dto = new RaterAvoidDto();
        dto.setCycleid(CYCLE);
        dto.setRatergroupid(GROUP);
        dto.setMode("ids");
        dto.setIds(List.of("r1"));
        dto.setReason("  长期出差  ");

        RaterPickResult result = service.avoid(dto);

        assertEquals(1, result.getChanged());
        verify(raterListDao).updateStateByIds(eq(List.of("r1")), eq("3"), eq("长期出差"), eq("NONE"), any());
        verify(auditService).append(eq("SHEET"), eq(SHEET_A), eq("RATER_AVOID"), any(), any(), eq("长期出差"));
    }

    @Test
    void avoid_blank_and_oversize_reason_rejected() {
        stubCycle("3", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "1", "NONE")));
        RaterAvoidDto dto = new RaterAvoidDto();
        dto.setCycleid(CYCLE);
        dto.setRatergroupid(GROUP);
        dto.setMode("ids");
        dto.setIds(List.of("r1"));

        dto.setReason("  ");
        assertThrows(RuntimeException.class, () -> service.avoid(dto));
        dto.setReason("x".repeat(513));
        assertThrows(RuntimeException.class, () -> service.avoid(dto));
        verify(raterListDao, never()).updateStateByIds(anyList(), any(), any(), any(), any());
    }

    @Test
    void avoid_system_undrawn_rejected() {
        stubCycle("3", "1");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "3", "NONE")));
        RaterAvoidDto dto = new RaterAvoidDto();
        dto.setCycleid(CYCLE);
        dto.setRatergroupid(GROUP);
        dto.setMode("ids");
        dto.setIds(List.of("r1"));
        dto.setReason("测试");

        assertThrows(RuntimeException.class, () -> service.avoid(dto));
    }

    @Test
    void avoid_same_reason_idempotent() {
        stubCycle("3", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        PerfRaterList avoided = row("r1", SHEET_A, "u1", "3", "someone");
        avoided.setReason("出差");
        stubGroupRows(List.of(avoided));
        RaterAvoidDto dto = new RaterAvoidDto();
        dto.setCycleid(CYCLE);
        dto.setRatergroupid(GROUP);
        dto.setMode("ids");
        dto.setIds(List.of("r1"));
        dto.setReason("出差");

        assertEquals(0, service.avoid(dto).getChanged());
        verify(raterListDao, never()).updateStateByIds(anyList(), any(), any(), any(), any());
    }

    /*--------------------------------- F2b-2 对账挂载 ---------------------------------*/

    @Test
    @SuppressWarnings("unchecked")
    void pick_change_invokes_reconcile_with_affected_sheet_ids() {
        stubCycle("4", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("2")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "1", "NONE")));

        service.changeState(pickDto("2", List.of("r1")));

        ArgumentCaptor<List<String>> sheetCaptor = ArgumentCaptor.forClass(List.class);
        verify(etaskReconcileService).reconcileRaterGroup(
                any(), any(), eq(GROUP), sheetCaptor.capture(), any());
        assertEquals(List.of(SHEET_A), sheetCaptor.getValue());
    }

    @Test
    void zero_change_skips_reconcile() {
        stubCycle("3", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        //已是选中态，再圈入幂等 0 变更
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "2", "someone")));

        RaterPickResult result = service.changeState(pickDto("2", List.of("r1")));

        assertEquals(0, result.getChanged());
        verify(etaskReconcileService, never())
                .reconcileRaterGroup(any(), any(), any(), anyList(), any());
    }

    @Test
    void avoid_invokes_reconcile() {
        stubCycle("4", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("2")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "1", "NONE")));
        RaterAvoidDto dto = new RaterAvoidDto();
        dto.setCycleid(CYCLE);
        dto.setRatergroupid(GROUP);
        dto.setMode("ids");
        dto.setIds(List.of("r1"));
        dto.setReason("回避测试");

        service.avoid(dto);

        verify(etaskReconcileService).reconcileRaterGroup(
                any(), any(), eq(GROUP), anyList(), any());
    }

    /*--------------------------------- 模板 ---------------------------------*/

    private RaterTemplateDto templateDto() {
        RaterTemplateDto dto = new RaterTemplateDto();
        dto.setCycleid(CYCLE);
        dto.setRatergroupid(GROUP);
        dto.setSourcesheetid(SHEET_A);
        dto.setTargetsheetids(new ArrayList<>(List.of(SHEET_A, SHEET_B)));
        return dto;
    }

    private void stubSheets() {
        PerfSheet a = new PerfSheet();
        a.setId(SHEET_A);
        a.setCycleid(CYCLE);
        a.setState("1");
        a.setObjname("张三");
        PerfSheet b = new PerfSheet();
        b.setId(SHEET_B);
        b.setCycleid(CYCLE);
        b.setState("1");
        b.setObjname("李四");
        when(sheetDao.findById(SHEET_A)).thenReturn(a);
        when(sheetDao.listByCycle(CYCLE)).thenReturn(List.of(a, b));
    }

    @Test
    void template_preview_counts_pick_unpick_skipped_and_excludes_source() {
        stubCycle("3", "2");
        stubSheets();
        //源表 A：u1/u2 已圈；目标表 B：u1 已圈（保留）、u2 候选（圈入）、u3 已圈（移出）、u4 回避（跳过）
        List<PerfRaterList> rows = List.of(
                row("a1", SHEET_A, "u1", "2", "someone"),
                row("a2", SHEET_A, "u2", "2", "someone"),
                row("b1", SHEET_B, "u1", "2", "someone"),
                row("b2", SHEET_B, "u2", "1", "NONE"),
                row("b3", SHEET_B, "u3", "2", "someone"),
                row("b4", SHEET_B, "u4", "3", "someone"));
        stubGroupRows(rows);

        RaterTemplateResult result = service.previewTemplate(templateDto());

        assertEquals(2, result.getSourcePickCount());
        assertEquals(1, result.getTargetCount()); //源表 A 被剔除，只剩 B
        assertEquals(1, result.getPickRows());    //u2 圈入
        assertEquals(1, result.getUnpickRows());  //u3 移出
        assertEquals(1, result.getSkippedAvoidRows()); //u4 回避不动
        verify(raterListDao, never()).updateStateByIds(anyList(), any(), any(), any(), any());
    }

    @Test
    void template_apply_writes_two_batches_and_audits() {
        stubCycle("3", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        stubSheets();
        List<PerfRaterList> rows = List.of(
                row("a1", SHEET_A, "u1", "2", "someone"),
                row("b1", SHEET_B, "u1", "1", "NONE"),
                row("b2", SHEET_B, "u2", "2", "someone"));
        stubGroupRows(rows);

        RaterTemplateResult result = service.applyTemplate(templateDto());

        assertEquals(1, result.getPickRows());
        assertEquals(1, result.getUnpickRows());
        verify(raterListDao).updateStateByIds(eq(List.of("b1")), eq("2"), isNull(), eq("NONE"), any());
        verify(raterListDao).updateStateByIds(eq(List.of("b2")), eq("1"), isNull(), eq("NONE"), any());
        verify(auditService, org.mockito.Mockito.times(2))
                .append(eq("SHEET"), eq(SHEET_B), eq("RATER_TEMPLATE"), any(), any(), any());
    }

    @Test
    void template_denied_in_direct_mode() {
        stubCycle("3", "1");
        stubSheets();
        stubGroupRows(List.of(row("a1", SHEET_A, "u1", "2", "NONE")));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.previewTemplate(templateDto()));
        assertTrue(ex.getMessage().contains("仅 HR 圈定档"));
    }

    @Test
    void template_apply_rejected_when_frozen_but_preview_allowed() {
        stubCycle("4", "2");
        stubSheets();
        stubGroupRows(List.of(row("a1", SHEET_A, "u1", "2", "someone"),
                row("b1", SHEET_B, "u1", "1", "NONE")));
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("3")));

        //预览不做冻结闸
        assertEquals(1, service.previewTemplate(templateDto()).getPickRows());
        //执行被冻结闸拦截
        assertThrows(RuntimeException.class, () -> service.applyTemplate(templateDto()));
    }

    /*--------------------------------- 查询富化 ---------------------------------*/

    @Test
    @SuppressWarnings("unchecked")
    void query_enriches_hr_status_and_org_name() {
        stubCycle("3", "2");
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "1", "NONE"),
                row("r4", SHEET_A, "u4", "1", "NONE")));
        PersonProfile profile = new PersonProfile();
        profile.setUserkey("u1");
        profile.setOrgname("研发部");
        profile.setPostname("工程师");
        when(scopeMapper.findPersonProfiles(anyList())).thenReturn(List.of(profile));
        DataResult dataResult = mock(DataResult.class);
        List<Map<String, Object>> page = new ArrayList<>(List.of(
                new java.util.HashMap<>(Map.of("CANDIDATEKEY", "u1", "PICKCNT", 2L, "READYCNT", 3L, "TOTALCNT", 4L)),
                new java.util.HashMap<>(Map.of("CANDIDATEKEY", "u4", "PICKCNT", 0L, "READYCNT", 1L, "TOTALCNT", 4L))));
        when(dataResult.getData()).thenReturn(page);
        when(raterListDao.queryRaterRows(any())).thenReturn(dataResult);

        RaterMatch match = new RaterMatch();
        match.setCycleid(CYCLE);
        match.setGroupid(GROUP);
        DataResult out = service.queryRaterPage(match, 1, 20);

        assertEquals(dataResult, out);
        Map<String, Object> u1Row = page.get(0);
        assertEquals("2", u1Row.get("HRSTATUS"));
        assertEquals("正式", u1Row.get("HRSTATUSNAME"));
        assertEquals("研发部", u1Row.get("ORGNAME"));
        Map<String, Object> u4Row = page.get(1);
        assertEquals("X", u4Row.get("HRSTATUS"));
        assertNull(u4Row.get("ORGNAME"));
        //SQL 子查询列 PICKCNT/READYCNT 随富化透传，服务层不得重建行 Map 丢列
        assertEquals(2L, u1Row.get("PICKCNT"));
        assertEquals(0L, u4Row.get("PICKCNT"));
        assertEquals(3L, u1Row.get("READYCNT"));
        assertEquals(1L, u4Row.get("READYCNT"));
        assertEquals(4L, u1Row.get("TOTALCNT"));
        assertEquals(4L, u4Row.get("TOTALCNT"));
    }

    @Test
    void query_default_sort_groups_by_sheet_then_ctime() {
        //回归：addDefaultSort 是单值字段会互相覆盖，多字段排序必须走 addSort（真机抓出：被评人未聚组）
        stubCycle("3", "2");
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "1", "NONE")));
        DataResult dataResult = mock(DataResult.class);
        when(dataResult.getData()).thenReturn(List.of());
        ArgumentCaptor<org.farm2.tools.db.DataQuery> captor =
                ArgumentCaptor.forClass(org.farm2.tools.db.DataQuery.class);
        when(raterListDao.queryRaterRows(captor.capture())).thenReturn(dataResult);

        RaterMatch match = new RaterMatch();
        match.setCycleid(CYCLE);
        match.setGroupid(GROUP);
        service.queryRaterPage(match, 1, 20);

        org.farm2.tools.db.DataQuery query = captor.getValue();
        query.setSql("*", "T"); //补 from 避免 getRunSql 空指针；排序片段与 from 无关
        String sql = query.getRunSql()[0];
        assertTrue(sql.contains("ORDER BY A.SHEETID ASC,A.CTIME ASC"), sql);
    }

    @Test
    void foreign_ids_rejected_in_ids_mode() {
        stubCycle("3", "2");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window("1")));
        stubGroupRows(List.of(row("r1", SHEET_A, "u1", "1", "NONE")));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.changeState(pickDto("2", List.of("r1", "ghost"))));
        assertTrue(ex.getMessage().contains("不属于当前 360 组"));
    }
}
