package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfAppealDao;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.AppealCountRow;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.confirm.ConfirmDeadlineDto;
import org.farm2.perf.dto.confirm.ConfirmSchemeView;
import org.farm2.perf.dto.confirm.ConfirmStatsView;
import org.farm2.perf.dto.confirm.ConfirmTodoQuery;
import org.farm2.perf.dto.confirm.MyPendingConfirmView;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.cycle.PerfBatchResult;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfConfirmServiceImpl 状态机/护栏/批量/统计单测（F1b M2，Mockito 无 DB）。
 * 条件 UPDATE 的真实谓词正确性进真机冒烟清单，本类锁服务层分流、审计与联动编排。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfConfirmServiceImplTest {

    private static final String ME = "zhang_san";
    private static final String MGR = "li_si";
    private static final String SHEET_ID = "sheet1";
    private static final String CYCLE_ID = "cycle1";
    private static final String NOW = "20261115101010";

    @Mock private PerfSheetDao perfSheetDao;
    @Mock private PerfSheetMapper perfSheetMapper;
    @Mock private PerfCycleDao perfCycleDao;
    @Mock private PerfCycleMapper perfCycleMapper;
    @Mock private PerfAuditServiceInter auditService;
    @Mock private ConfSnapshotParser snapshotParser;
    @Mock private ConfirmSchemeAssembler schemeAssembler;
    @Mock private PerfAppealDao appealDao;
    //P8-2：2→3 收口器为字段注入，手工塞 mock
    @Mock private PerfCycleStageAdvancer stageAdvancer;
    //门户 E2 方案名富化为字段注入，手工塞 mock；默认 Mockito 返空表=方案名落空 null
    @Mock private PerfProjectDao perfProjectDao;

    private PerfConfirmServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PerfConfirmServiceImpl(perfSheetDao, perfSheetMapper, perfCycleDao,
                perfCycleMapper, auditService, snapshotParser, schemeAssembler, appealDao);
        //无代理自注入：批量编排直接调本类 @Transactional 方法（mapper 全 mock，事务行为与真机等价）
        ReflectionTestUtils.setField(service, "self", service);
        ReflectionTestUtils.setField(service, "stageAdvancer", stageAdvancer);
        ReflectionTestUtils.setField(service, "perfProjectDao", perfProjectDao);
        //强制推进默认成功（mock 收口器返 1），具体用例可覆盖；类为 LENIENT 模式，未命中的 stub 不报错
        when(stageAdvancer.forceEnterExecution(any(), any(), any())).thenReturn(1);
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfSheet sheet(String sstate, String self, String mgr) {
        PerfSheet s = new PerfSheet();
        s.setId(SHEET_ID);
        s.setState("1");
        s.setCycleid(CYCLE_ID);
        s.setObjkey(ME);
        s.setObjname("张三");
        s.setMgrkey(MGR);
        s.setSstate(sstate);
        s.setSelfconfirm(self);
        s.setMgrconfirm(mgr);
        return s;
    }

    private PerfCycle cycle(String cstate) {
        PerfCycle c = new PerfCycle();
        c.setId(CYCLE_ID);
        c.setState("1");
        c.setCstate(cstate);
        return c;
    }

    private ConfSnapshot snapshot(boolean mgrMode) {
        ConfSnapshot snap = new ConfSnapshot();
        ConfSnapshot.Project p = new ConfSnapshot.Project();
        p.setNeedConfirm(true);
        p.setNeedMgrConfirm(mgrMode);
        snap.setProject(p);
        return snap;
    }

    private ConfSnapshot resultSnapshot() {
        ConfSnapshot snap = snapshot(true);
        snap.getProject().setNoGrade(false);
        snap.getProject().setGradeJson("{\"grades\":["
                + "{\"key\":\"A\",\"name\":\"优秀\",\"sort\":1},"
                + "{\"key\":\"B\",\"name\":\"良好\",\"sort\":2}]}");
        return snap;
    }

    private void stubConfirmable(PerfSheet s, PerfCycle c) {
        when(perfSheetDao.findById(SHEET_ID)).thenReturn(s);
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(c);
    }

    /*--------------------------------- 本人确认 ---------------------------------*/

    @Test
    void selfConfirm_success_auditsAndTriesAdvance() {
        PerfSheet s = sheet("1", "0", "0");
        stubConfirmable(s, cycle("2"));
        when(perfSheetMapper.confirmSelf(eq(SHEET_ID), eq(ME), any())).thenReturn(1);
        when(perfSheetMapper.advanceIfConfirmed(eq(SHEET_ID), any())).thenReturn(0);

        service.selfConfirm(SHEET_ID, ME);

        //第三参为运行时时间戳，用 any() 匹配（NOW 常量仅作夹具说明，不参与断言）
        verify(perfSheetMapper).confirmSelf(eq(SHEET_ID), eq(ME), any());
        verify(auditService).append(eq("SHEET"), eq(SHEET_ID), eq("CONFIRM_SELF"),
                any(), any(), any());
        //未双签齐：表不推进，周期推进不触发（P8-2：收口器不应被调用）
        verify(stageAdvancer, never()).tryEnterExecutionByAllConfirmed(any(), any());
    }

    @Test
    void selfConfirm_whenBothSigned_advancesSheetAndCycle() {
        PerfSheet s = sheet("1", "0", "1");//上级已先签（B 案乱序），本人签完即齐
        stubConfirmable(s, cycle("2"));
        when(perfSheetMapper.confirmSelf(any(), any(), any())).thenReturn(1);
        when(perfSheetMapper.advanceIfConfirmed(any(), any())).thenReturn(1);

        service.selfConfirm(SHEET_ID, ME);

        verify(perfSheetMapper).advanceIfConfirmed(eq(SHEET_ID), any());
        //P8-2：周期推进收口到 stageAdvancer
        verify(stageAdvancer).tryEnterExecutionByAllConfirmed(eq(CYCLE_ID), any());
    }

    @Test
    void selfConfirm_rejectsNonOwner() {
        stubConfirmable(sheet("1", "0", "0"), cycle("2"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.selfConfirm(SHEET_ID, "intruder"));
        assertTrue(ex.getMessage().contains("本人"));
        verify(perfSheetMapper, never()).confirmSelf(any(), any(), any());
    }

    @Test
    void selfConfirm_rejectsDuplicate() {
        stubConfirmable(sheet("1", "1", "0"), cycle("2"));
        assertThrows(RuntimeException.class, () -> service.selfConfirm(SHEET_ID, ME));
        verify(perfSheetMapper, never()).confirmSelf(any(), any(), any());
    }

    @Test
    void selfConfirm_rejectsSpecialState9() {
        stubConfirmable(sheet("9", "0", "0"), cycle("2"));
        assertThrows(RuntimeException.class, () -> service.selfConfirm(SHEET_ID, ME));
        verify(perfSheetMapper, never()).confirmSelf(any(), any(), any());
    }

    @Test
    void selfConfirm_rejectsStoppedCycle() {
        stubConfirmable(sheet("1", "0", "0"), cycle("8"));
        assertThrows(RuntimeException.class, () -> service.selfConfirm(SHEET_ID, ME));
    }

    /*--------------------------------- 上级复核 ---------------------------------*/

    @Test
    void mgrConfirm_success() {
        PerfSheet s = sheet("1", "1", "0");
        stubConfirmable(s, cycle("2"));
        when(perfSheetMapper.confirmMgr(eq(SHEET_ID), eq(MGR), any())).thenReturn(1);
        when(perfSheetMapper.advanceIfConfirmed(any(), any())).thenReturn(1);

        service.mgrConfirm(SHEET_ID, MGR);

        verify(perfSheetMapper).confirmMgr(eq(SHEET_ID), eq(MGR), any());
        verify(auditService).append(eq("SHEET"), eq(SHEET_ID), eq("CONFIRM_MGR"), any(), any(), any());
        //P8-2：周期推进收口到 stageAdvancer
        verify(stageAdvancer).tryEnterExecutionByAllConfirmed(eq(CYCLE_ID), any());
    }

    @Test
    void mgrConfirm_rejectsNoneManager() {
        PerfSheet s = sheet("1", "0", "0");
        s.setMgrkey("NONE");
        stubConfirmable(s, cycle("2"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.mgrConfirm(SHEET_ID, "anyone"));
        assertTrue(ex.getMessage().contains("无直属上级"));
        verify(perfSheetMapper, never()).confirmMgr(any(), any(), any());
    }

    @Test
    void mgrConfirm_rejectsWrongManager() {
        stubConfirmable(sheet("1", "0", "0"), cycle("2"));
        assertThrows(RuntimeException.class, () -> service.mgrConfirm(SHEET_ID, "other_boss"));
        verify(perfSheetMapper, never()).confirmMgr(any(), any(), any());
    }

    @Test
    void mgrConfirm_rejectsDuplicate() {
        stubConfirmable(sheet("1", "0", "1"), cycle("2"));
        assertThrows(RuntimeException.class, () -> service.mgrConfirm(SHEET_ID, MGR));
    }

    /*--------------------------------- 管理员强制 ---------------------------------*/

    @Test
    void forceConfirmSingle_dualSign_flipsBothBits() {
        PerfSheet s = sheet("1", "0", "0");
        stubConfirmable(s, cycle("2"));
        when(snapshotParser.parse(any())).thenReturn(snapshot(true));
        when(perfSheetMapper.forceConfirm(eq(SHEET_ID), any(), eq(1), eq(1))).thenReturn(1);
        when(perfSheetMapper.advanceIfConfirmed(any(), any())).thenReturn(1);

        String name = service.forceConfirmSingle(SHEET_ID, null, "admin");

        assertEquals("张三", name);
        verify(perfSheetMapper).forceConfirm(eq(SHEET_ID), any(), eq(1), eq(1));
        verify(auditService).append(eq("SHEET"), eq(SHEET_ID), eq("CONFIRM_FORCE"), any(), any(), any());
        //P8-2：周期推进收口到 stageAdvancer
        verify(stageAdvancer).tryEnterExecutionByAllConfirmed(eq(CYCLE_ID), any());
    }

    @Test
    void forceConfirmSingle_selfOnly_flipsSelfBitOnly() {
        PerfSheet s = sheet("1", "0", "1");//MGR 启动已占位
        stubConfirmable(s, cycle("2"));
        when(snapshotParser.parse(any())).thenReturn(snapshot(false));
        when(perfSheetMapper.forceConfirm(eq(SHEET_ID), any(), eq(1), eq(0))).thenReturn(1);

        service.forceConfirmSingle(SHEET_ID, null, "admin");

        verify(perfSheetMapper).forceConfirm(eq(SHEET_ID), any(), eq(1), eq(0));
    }

    @Test
    void forceConfirmSingle_rejectsState9() {
        stubConfirmable(sheet("9", "0", "0"), cycle("2"));
        assertThrows(RuntimeException.class, () -> service.forceConfirmSingle(SHEET_ID, null, "admin"));
        verify(perfSheetMapper, never()).forceConfirm(any(), any(), anyInt(), anyInt());
    }

    @Test
    void forceConfirm_batchPartialFailureDoesNotCascade() {
        PerfSheet ok = sheet("1", "0", "0");
        ok.setId("ok");
        PerfSheet bad = sheet("1", "0", "0");
        bad.setId("bad");
        when(perfSheetDao.findById("ok")).thenReturn(ok);
        when(perfSheetDao.findById("bad")).thenReturn(bad);
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("2"));
        when(snapshotParser.parse(any())).thenReturn(snapshot(true));
        when(perfSheetMapper.forceConfirm(eq("ok"), any(), anyInt(), anyInt())).thenReturn(1);
        when(perfSheetMapper.forceConfirm(eq("bad"), any(), anyInt(), anyInt())).thenReturn(0);

        PerfBatchResult<Void> result = service.forceConfirm(List.of("ok", "bad"), null, "admin");

        assertEquals(2, result.getTotal());
        assertEquals(1, result.getSucceeded());
        assertEquals(1, result.getItems().stream().filter(i -> !i.isSuccess()).count());
        //成功的那条仍有审计，失败的不产生审计
        verify(auditService).append(eq("SHEET"), eq("ok"), eq("CONFIRM_FORCE"), any(), any(), any());
        verify(auditService, never()).append(eq("SHEET"), eq("bad"), any(), any(), any(), any());
    }

    /*--------------------------------- 周期强制推进/改期 ---------------------------------*/

    @Test
    void forceAdvanceCycle_success() {
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("2"));
        //P8-2：强制推进收口到 stageAdvancer（setUp 默认 stub 返 1）
        service.forceAdvanceCycle(CYCLE_ID, "admin");

        verify(stageAdvancer).forceEnterExecution(eq(CYCLE_ID), any(), eq("admin"));
        verify(auditService).append(eq("CYCLE"), eq(CYCLE_ID), eq("CONFIRM_ADVANCE"), any(), any(), any());
    }

    @Test
    void forceAdvanceCycle_rejectsNonConfirmState() {
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("3"));
        assertThrows(RuntimeException.class, () -> service.forceAdvanceCycle(CYCLE_ID, "admin"));
        verify(stageAdvancer, never()).forceEnterExecution(any(), any(), any());
    }

    @Test
    void forceAdvanceCycle_zeroRowThrows() {
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("2"));
        //P8-2：收口器返 0 模拟条件 UPDATE 未命中，service 应抛"强制推进失败"
        when(stageAdvancer.forceEnterExecution(any(), any(), any())).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.forceAdvanceCycle(CYCLE_ID, "admin"));
    }

    /** 方案 A：待确认正常人由强制推进逐张代签，全部成功后周期才推进，逐人 CONFIRM_FORCE 留痕 */
    @Test
    void forceAdvanceCycle_withPendingSheets_forceConfirmsEachThenAdvances() {
        PerfSheet s1 = sheet("1", "0", "0");
        s1.setId("p1");
        s1.setExempttype("0");
        PerfSheet s2 = sheet("1", "0", "0");
        s2.setId("p2");
        s2.setExempttype("0");
        when(perfSheetDao.listByCycle(CYCLE_ID)).thenReturn(List.of(s1, s2));
        when(perfSheetDao.findById("p1")).thenReturn(s1);
        when(perfSheetDao.findById("p2")).thenReturn(s2);
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("2"));
        when(snapshotParser.parse(any())).thenReturn(snapshot(true));
        when(perfSheetMapper.forceConfirm(any(), any(), anyInt(), anyInt())).thenReturn(1);

        service.forceAdvanceCycle(CYCLE_ID, "admin");

        //两张待确认表都被代签（双签模式 maskSelf=maskMgr=1）
        verify(perfSheetMapper).forceConfirm(eq("p1"), any(), eq(1), eq(1));
        verify(perfSheetMapper).forceConfirm(eq("p2"), any(), eq(1), eq(1));
        verify(auditService, org.mockito.Mockito.times(2))
                .append(eq("SHEET"), any(), eq("CONFIRM_FORCE"), any(), any(), any());
        //P8-2：强制推进收口到 stageAdvancer
        verify(stageAdvancer).forceEnterExecution(eq(CYCLE_ID), any(), eq("admin"));
        //周期审计 after 记录代签人数
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> afterCap = ArgumentCaptor.forClass(Map.class);
        verify(auditService).append(eq("CYCLE"), eq(CYCLE_ID), eq("CONFIRM_ADVANCE"),
                any(), afterCap.capture(), any());
        assertEquals(2, afterCap.getValue().get("forceConfirmed"));
    }

    /** 方案 A：有人代签失败时周期停留确认态，已成功者独立事务不回滚（部分失败不连坐） */
    @Test
    void forceAdvanceCycle_partialFailure_keepsCycleInConfirmState() {
        PerfSheet ok = sheet("1", "0", "0");
        ok.setId("ok");
        ok.setExempttype("0");
        PerfSheet bad = sheet("1", "0", "0");
        bad.setId("bad");
        bad.setExempttype("0");
        when(perfSheetDao.listByCycle(CYCLE_ID)).thenReturn(List.of(ok, bad));
        when(perfSheetDao.findById("ok")).thenReturn(ok);
        when(perfSheetDao.findById("bad")).thenReturn(bad);
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("2"));
        when(snapshotParser.parse(any())).thenReturn(snapshot(true));
        when(perfSheetMapper.forceConfirm(eq("ok"), any(), anyInt(), anyInt())).thenReturn(1);
        when(perfSheetMapper.forceConfirm(eq("bad"), any(), anyInt(), anyInt())).thenReturn(0);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.forceAdvanceCycle(CYCLE_ID, "admin"));
        assertTrue(ex.getMessage().contains("周期未推进"));
        //周期 UPDATE 与周期审计均不产生（P8-2：收口器不被调用）
        verify(stageAdvancer, never()).forceEnterExecution(any(), any(), any());
        verify(auditService, never()).append(eq("CYCLE"), any(), eq("CONFIRM_ADVANCE"),
                any(), any(), any());
        //成功者的代签审计保留（独立事务已提交语义）
        verify(auditService).append(eq("SHEET"), eq("ok"), eq("CONFIRM_FORCE"), any(), any(), any());
    }

    /** 末张表确认已触发 NOT EXISTS 自动推进时，强制推进不重复 UPDATE，只补周期审计 */
    @Test
    void forceAdvanceCycle_alreadyAutoAdvanced_skipsDuplicateUpdate() {
        PerfSheet s1 = sheet("1", "0", "0");
        s1.setId("p1");
        s1.setExempttype("0");
        when(perfSheetDao.listByCycle(CYCLE_ID)).thenReturn(List.of(s1));
        when(perfSheetDao.findById("p1")).thenReturn(s1);
        //调用次序：入口护栏查①、requireConfirmableSheet 查②均为确认中，代签后重读③=已自动推进
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("2"), cycle("2"), cycle("3"));
        when(snapshotParser.parse(any())).thenReturn(snapshot(false));
        when(perfSheetMapper.forceConfirm(any(), any(), anyInt(), anyInt())).thenReturn(1);

        service.forceAdvanceCycle(CYCLE_ID, "admin");

        //周期已自动推进到 3，force 路径不再调收口器强制推进
        verify(stageAdvancer, never()).forceEnterExecution(any(), any(), any());
        verify(auditService).append(eq("CYCLE"), eq(CYCLE_ID), eq("CONFIRM_ADVANCE"),
                any(), any(), any());
    }

    @Test
    void changeDeadline_success() {
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("2"));
        when(perfCycleMapper.updateConfirmDeadline(any(), any(), any(), any())).thenReturn(1);
        String future = LocalDate.now().plusDays(5).format(DateTimeFormatter.ofPattern("yyyyMMdd"));

        service.changeDeadline(CYCLE_ID, future, "admin");

        verify(perfCycleMapper).updateConfirmDeadline(eq(CYCLE_ID), eq(future), any(), eq("admin"));
        verify(auditService).append(eq("CYCLE"), eq(CYCLE_ID), eq("CONFIRM_DEADLINE_CHANGE"),
                any(), any(), any());
    }

    @Test
    void changeDeadline_rejectsPastDate() {
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("2"));
        String past = LocalDate.now().minusDays(1).format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        assertThrows(RuntimeException.class, () -> service.changeDeadline(CYCLE_ID, past, "admin"));
        verify(perfCycleMapper, never()).updateConfirmDeadline(any(), any(), any(), any());
    }

    @Test
    void changeDeadline_rejectsNonConfirmState() {
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("3"));
        assertThrows(RuntimeException.class,
                () -> service.changeDeadline(CYCLE_ID, "20991231", "admin"));
    }

    @Test
    void changeDeadline_rejectsBadFormat() {
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("2"));
        assertThrows(RuntimeException.class,
                () -> service.changeDeadline(CYCLE_ID, "2099-12-31", "admin"));
    }

    @Test
    void changeDeadline_zeroRowThrows() {
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("2"));
        when(perfCycleMapper.updateConfirmDeadline(any(), any(), any(), any())).thenReturn(0);
        assertThrows(RuntimeException.class,
                () -> service.changeDeadline(CYCLE_ID, "20991231", "admin"));
    }

    /*--------------------------------- 统计 ---------------------------------*/

    @Test
    void confirmStats_mapsFourCounters() {
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("2"));
        when(perfSheetMapper.countConfirmStats(CYCLE_ID)).thenReturn(Map.of(
                "dueTotal", 5L, "doneCount", 3L, "pendingCount", 2L, "exemptCount", 1L));

        ConfirmStatsView view = service.confirmStats(CYCLE_ID);

        assertEquals(5, view.getDueTotal());
        assertEquals(3, view.getDoneCount());
        assertEquals(2, view.getPendingCount());
        assertEquals(1, view.getExemptCount());
    }

    /*--------------------------------- 混排待办 ---------------------------------*/

    @Test
    void mineConfirm_normalScope_defaultsToRunningAndPublishedWithIdentityScope() {
        DataResult expected = new DataResult(List.of(), 1, 20, 0);
        when(perfSheetDao.queryData(any(DataQuery.class))).thenReturn(expected);
        when(perfCycleDao.findConfirmBriefByIds(any())).thenReturn(List.of());

        DataResult actual = service.mineConfirm(new ConfirmTodoQuery(), ME);

        assertEquals(expected, actual);
        ArgumentCaptor<DataQuery> cap = ArgumentCaptor.forClass(DataQuery.class);
        verify(perfSheetDao).queryData(cap.capture());
        String rules = cap.getValue().getRules().stream().map(Object::toString).toList().toString();
        //默认绩效记录含未结束 1~6 与已发布 7，成绩发布后不能再从默认页消失
        assertTrue(rules.contains("'1','2','3','4','5','6','7'"), rules);
        assertFalse(rules.contains("'8'"), "已停止不得混入默认绩效记录：" + rules);
        //身份范围保留：被考核人或直属上级
        assertTrue(rules.contains("OBJKEY") && rules.contains("MGRKEY"), rules);
        //待办置顶不变；同态内创建时间倒序，避免新发布结果被旧记录淹没
        assertEquals("A.SSTATE", cap.getValue().getSorts().get(0).getField());
        assertEquals(DBSort.SORT_TYPE.ASC, cap.getValue().getSorts().get(0).getSort_type());
        assertEquals("A.CTIME", cap.getValue().getSorts().get(1).getField());
        assertEquals(DBSort.SORT_TYPE.DESC, cap.getValue().getSorts().get(1).getSort_type());
    }

    @Test
    void mineConfirm_stoppedScope_onlyUsesStoppedCycleState() {
        DataResult expected = new DataResult(List.of(), 1, 20, 0);
        when(perfSheetDao.queryData(any(DataQuery.class))).thenReturn(expected);
        when(perfCycleDao.findConfirmBriefByIds(any())).thenReturn(List.of());
        ConfirmTodoQuery q = new ConfirmTodoQuery();
        q.setScope("stopped");

        service.mineConfirm(q, ME);

        ArgumentCaptor<DataQuery> cap = ArgumentCaptor.forClass(DataQuery.class);
        verify(perfSheetDao).queryData(cap.capture());
        //已停止档只含 8；已发布 7 属默认绩效记录，同时仍是业务流程终态
        String rules = cap.getValue().getRules().stream().map(Object::toString).toList().toString();
        assertTrue(rules.contains("CSTATE IN ('8')"), rules);
        assertFalse(rules.contains("'7'"), rules);
        assertFalse(rules.contains("SELFCONFIRM = '0'"), rules);
    }

    @Test
    void mineConfirm_keywordFiltersInMemory() {
        //enrichRows 会对行 put 富化列，必须用可变 HashMap，不能用 Map.of
        Map<String, Object> hit = new java.util.HashMap<>(
                Map.of("ID", "s1", "OBJNAME", "张三", "CYCLEID", CYCLE_ID));
        Map<String, Object> miss = new java.util.HashMap<>(
                Map.of("ID", "s2", "OBJNAME", "王五", "CYCLEID", CYCLE_ID));
        when(perfSheetDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(new java.util.ArrayList<>(List.of(hit, miss)), 1, 20, 2));
        PerfCycle c = cycle("2");
        c.setName("考核周期");
        when(perfCycleDao.findConfirmBriefByIds(any())).thenReturn(List.of(c));
        ConfirmTodoQuery q = new ConfirmTodoQuery();
        q.setKeyword("张");

        DataResult result = service.mineConfirm(q, ME);

        assertEquals(1, result.getTotalSize());
        assertEquals("张三", ((Map<?, ?>) result.getData().get(0)).get("OBJNAME"));
    }

    @Test
    void mineConfirm_enrichesProjectNameFromCycleProjectId() {
        //门户 E2：周期 PROJECTID 二次窄查 PERF_PROJECT 翻译方案名，入 PROJECTNAME 供前端作首标题
        Map<String, Object> row = new HashMap<>(Map.of("ID", "s1", "OBJNAME", "张三", "CYCLEID", CYCLE_ID));
        when(perfSheetDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(new ArrayList<>(List.of(row)), 1, 20, 1));
        PerfCycle c = cycle("2");
        c.setName("2026年度考核");
        c.setProjectid("p1");
        when(perfCycleDao.findConfirmBriefByIds(any())).thenReturn(List.of(c));
        PerfProject project = new PerfProject();
        project.setId("p1");
        project.setName("2026销售线年度考核方案");
        when(perfProjectDao.findBriefByIds(any())).thenReturn(List.of(project));

        DataResult result = service.mineConfirm(new ConfirmTodoQuery(), ME);

        Map<?, ?> out = (Map<?, ?>) result.getData().get(0);
        assertEquals("2026销售线年度考核方案", out.get("PROJECTNAME"));
        assertEquals("2026年度考核", out.get("CYCLENAME"));
    }

    @Test
    void mineConfirm_projectNameNullWhenProjectDeleted() {
        //项目软删：项目窄查落空，PROJECTNAME 留 null（前端回退周期名），富化不炸
        Map<String, Object> row = new HashMap<>(Map.of("ID", "s1", "OBJNAME", "张三", "CYCLEID", CYCLE_ID));
        when(perfSheetDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(new ArrayList<>(List.of(row)), 1, 20, 1));
        PerfCycle c = cycle("2");
        c.setProjectid("gone");
        when(perfCycleDao.findConfirmBriefByIds(any())).thenReturn(List.of(c));
        when(perfProjectDao.findBriefByIds(any())).thenReturn(List.of());

        DataResult result = service.mineConfirm(new ConfirmTodoQuery(), ME);

        Map<?, ?> out = (Map<?, ?>) result.getData().get(0);
        assertNull(out.get("PROJECTNAME"));
    }

    @Test
    void mineConfirm_blankLoginRejected() {
        assertThrows(RuntimeException.class, () -> service.mineConfirm(new ConfirmTodoQuery(), "  "));
    }

    /*--------------------------------- P5-R2c S2：成绩列公示前剥离 ---------------------------------*/

    private Map<String, Object> scoreRow(String id, String cycleId) {
        //enrichRows 会 put/remove 列，必须可变 HashMap
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("ID", id);
        row.put("OBJNAME", "张三");
        row.put("CYCLEID", cycleId);
        row.put("TOTALSCORE", new java.math.BigDecimal("91.2500"));
        row.put("GRADE", "A");
        row.put("ORIGRADE", "B");
        row.put("RANKNO", 2);
        row.put("COEF", new java.math.BigDecimal("1.2000"));
        return row;
    }

    @Test
    void mineConfirm_enrichesOpenAppealCountAndDefaultsZero() {
        //R3a：一次 GROUP BY 窄查回填 OPENAPPEALCOUNT，无未办结单的行缺省 0
        PerfCycle c6 = cycle("6");
        when(snapshotParser.parse(c6)).thenReturn(resultSnapshot());
        when(perfCycleDao.findSnapshotsByIds(any())).thenReturn(List.of(c6));
        Map<String, Object> withAppeal = scoreRow("s1", CYCLE_ID);
        Map<String, Object> noAppeal = scoreRow("s2", CYCLE_ID);
        when(perfSheetDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(new ArrayList<>(List.of(withAppeal, noAppeal)), 1, 20, 2));
        when(perfCycleDao.findConfirmBriefByIds(any())).thenReturn(List.of(c6));
        AppealCountRow count = new AppealCountRow();
        count.setSheetid("s1");
        count.setCnt(2);
        when(appealDao.countOpenBySheets(any())).thenReturn(List.of(count));

        DataResult result = service.mineConfirm(new ConfirmTodoQuery(), ME);

        Map<?, ?> first = (Map<?, ?>) result.getData().get(0);
        Map<?, ?> second = (Map<?, ?>) result.getData().get(1);
        assertEquals(2, first.get("OPENAPPEALCOUNT"));
        assertEquals(0, second.get("OPENAPPEALCOUNT"), "GROUP BY 未返回的 sheet 必须缺省 0");
    }

    @Test
    void mineConfirm_appealCountMissingDoesNotBreakEnrichment() {
        //mock 未打桩返 null 的防护：真实 MyBatis 返空表，服务层不得 NPE，默认 0
        PerfCycle c6 = cycle("6");
        when(snapshotParser.parse(c6)).thenReturn(resultSnapshot());
        when(perfCycleDao.findSnapshotsByIds(any())).thenReturn(List.of(c6));
        Map<String, Object> row = scoreRow("s1", CYCLE_ID);
        when(perfSheetDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(new ArrayList<>(List.of(row)), 1, 20, 1));
        when(perfCycleDao.findConfirmBriefByIds(any())).thenReturn(List.of(c6));

        DataResult result = service.mineConfirm(new ConfirmTodoQuery(), ME);
        assertEquals(0, ((Map<?, ?>) result.getData().get(0)).get("OPENAPPEALCOUNT"));
    }

    @Test
    void mineConfirm_stripsFiveScoreColumnsBeforePublicity() {
        //D1：校准中 5（以及 1~4、8）成绩保密，五列逐行剥离；非成绩列保留
        Map<String, Object> row = scoreRow("s1", CYCLE_ID);
        when(perfSheetDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(new ArrayList<>(List.of(row)), 1, 20, 1));
        when(perfCycleDao.findConfirmBriefByIds(any())).thenReturn(List.of(cycle("5")));

        DataResult result = service.mineConfirm(new ConfirmTodoQuery(), ME);

        Map<?, ?> out = (Map<?, ?>) result.getData().get(0);
        for (String col : List.of("TOTALSCORE", "GRADE", "ORIGRADE", "RANKNO", "COEF")) {
            assertFalse(out.containsKey(col), "公示前不得泄漏列:" + col);
        }
        assertFalse(out.containsKey("GRADENAME"), "公示前也不得泄漏富化后的等次名称");
        assertEquals("张三", out.get("OBJNAME"));
        assertEquals("5", out.get("CSTATE"));
        verify(perfCycleDao, never()).findSnapshotsByIds(any());
    }

    @Test
    void mineConfirm_keepsScoreColumnsInPublicityAndPublished() {
        //6 公示中与 7 已发布都在默认 normal 档，保留五列，并按冻结字典补中文等次名。
        PerfCycle c6 = cycle("6");
        when(snapshotParser.parse(c6)).thenReturn(resultSnapshot());
        when(perfCycleDao.findSnapshotsByIds(any())).thenReturn(List.of(c6));
        when(perfSheetDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(new ArrayList<>(List.of(scoreRow("s6", CYCLE_ID))), 1, 20, 1));
        when(perfCycleDao.findConfirmBriefByIds(any())).thenReturn(List.of(c6));
        DataResult publicity = service.mineConfirm(new ConfirmTodoQuery(), ME);
        Map<?, ?> publicityRow = (Map<?, ?>) publicity.getData().get(0);
        assertEquals("A", publicityRow.get("GRADE"));
        assertEquals("优秀", publicityRow.get("GRADENAME"));
        assertEquals(2, publicityRow.get("RANKNO"));

        PerfCycle c7 = cycle("7");
        when(snapshotParser.parse(c7)).thenReturn(resultSnapshot());
        when(perfCycleDao.findSnapshotsByIds(any())).thenReturn(List.of(c7));
        ConfirmTodoQuery normal = new ConfirmTodoQuery();
        normal.setScope("normal");
        when(perfSheetDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(new ArrayList<>(List.of(scoreRow("s7", CYCLE_ID))), 1, 20, 1));
        when(perfCycleDao.findConfirmBriefByIds(any())).thenReturn(List.of(c7));
        DataResult done = service.mineConfirm(normal, ME);
        Map<?, ?> doneRow = (Map<?, ?>) done.getData().get(0);
        assertEquals("A", doneRow.get("GRADE"));
        assertEquals("优秀", doneRow.get("GRADENAME"));
        assertEquals(new java.math.BigDecimal("91.2500"), doneRow.get("TOTALSCORE"));
    }

    @Test
    void mineConfirm_stripsPerRowWhenCyclesMixed() {
        //同一响应跨周期时按行判定：5 态行剥离、6 态行保留，互不连坐
        Map<String, Object> secret = scoreRow("s5", "cycle5");
        Map<String, Object> open = scoreRow("s6", "cycle6");
        when(perfSheetDao.queryData(any(DataQuery.class)))
                .thenReturn(new DataResult(new ArrayList<>(List.of(secret, open)), 1, 20, 2));
        PerfCycle c5 = cycle("5");
        c5.setId("cycle5");
        PerfCycle c6 = cycle("6");
        c6.setId("cycle6");
        when(perfCycleDao.findConfirmBriefByIds(any())).thenReturn(List.of(c5, c6));
        when(perfCycleDao.findSnapshotsByIds(List.of("cycle6"))).thenReturn(List.of(c6));
        when(snapshotParser.parse(c6)).thenReturn(resultSnapshot());

        DataResult result = service.mineConfirm(new ConfirmTodoQuery(), ME);

        Map<?, ?> out5 = (Map<?, ?>) result.getData().get(0);
        Map<?, ?> out6 = (Map<?, ?>) result.getData().get(1);
        assertFalse(out5.containsKey("TOTALSCORE"));
        assertFalse(out5.containsKey("GRADE"));
        assertFalse(out5.containsKey("GRADENAME"));
        assertEquals("A", out6.get("GRADE"));
        assertEquals("优秀", out6.get("GRADENAME"));
        assertEquals(new java.math.BigDecimal("1.2000"), out6.get("COEF"));
    }

    /*--------------------------------- 知情卡属主/旁路（M3） ---------------------------------*/

    @Test
    void getConfirmScheme_ownerAllowedAndAssembled() {
        PerfSheet s = sheet("1", "0", "0");
        when(perfSheetDao.findById(SHEET_ID)).thenReturn(s);
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("2"));
        ConfirmSchemeView view = new ConfirmSchemeView();
        when(schemeAssembler.assemble(s)).thenReturn(view);

        assertSame(view, service.getConfirmScheme(SHEET_ID, ME));
        assertSame(view, service.getConfirmScheme(SHEET_ID, MGR),
                "直属上级也可读知情卡以便复核");
    }

    @Test
    void getConfirmScheme_outsiderRejected() {
        when(perfSheetDao.findById(SHEET_ID)).thenReturn(sheet("1", "0", "0"));
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("2"));
        assertThrows(RuntimeException.class, () -> service.getConfirmScheme(SHEET_ID, "intruder"));
        verify(schemeAssembler, never()).assemble(any());
    }

    @Test
    void getConfirmScheme_missingSheetRejected() {
        when(perfSheetDao.findById(SHEET_ID)).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.getConfirmScheme(SHEET_ID, ME));
    }

    @Test
    void getConfirmSchemeForAdmin_bypassesOwnerCheck() {
        PerfSheet s = sheet("1", "0", "0");
        when(perfSheetDao.findById(SHEET_ID)).thenReturn(s);
        when(perfCycleDao.findById(CYCLE_ID)).thenReturn(cycle("3"));
        ConfirmSchemeView view = new ConfirmSchemeView();
        when(schemeAssembler.assemble(s)).thenReturn(view);

        //管理员旁路不做属主校验，且已推进到 3 态仍可回看
        assertSame(view, service.getConfirmSchemeForAdmin(SHEET_ID));
    }

    /*--------------------------------- P6-4 门户 E1/E2 只读方法 ---------------------------------*/

    @Test
    void myPendingConfirm_nullSumBecomesZeroAndEmptyRows() {
        //零待办时 SUM 聚合返 null 行/空 Map，服务层归一为 0，不抛 NPE
        when(perfSheetMapper.countMyPendingConfirm(ME)).thenReturn(new HashMap<>());
        when(perfSheetMapper.listMyPendingConfirm(ME)).thenReturn(List.of());

        MyPendingConfirmView view = service.myPendingConfirm(ME);

        assertEquals(0, view.getSelfPending());
        assertEquals(0, view.getMgrPending());
        assertTrue(view.getRows().isEmpty());
    }

    @Test
    void myPendingConfirm_mapsLongCountsAndPassesRowsThrough() {
        Map<String, Object> stats = new HashMap<>();
        stats.put("SELFPENDING", 2L);
        stats.put("MGRPENDING", 1L);
        List<Map<String, Object>> rows = List.of(Map.of("SHEETID", "s1", "SELFFLAG", 1L));
        when(perfSheetMapper.countMyPendingConfirm(ME)).thenReturn(stats);
        when(perfSheetMapper.listMyPendingConfirm(ME)).thenReturn(rows);

        MyPendingConfirmView view = service.myPendingConfirm(ME);

        assertEquals(2, view.getSelfPending());
        assertEquals(1, view.getMgrPending());
        assertSame(rows, view.getRows());
    }

    @Test
    void myPendingConfirm_blankLoginRejected() {
        assertThrows(RuntimeException.class, () -> service.myPendingConfirm("  "));
        verify(perfSheetMapper, never()).countMyPendingConfirm(any());
    }

    @Test
    void listMineActiveRows_usesPageSizeAllAndOwnOnlyPredicate() {
        when(perfSheetDao.queryData(any(DataQuery.class))).thenReturn(new DataResult(List.of(), 0));

        List<Map<String, Object>> rows = service.listMineActiveRows(ME);

        assertTrue(rows.isEmpty());
        ArgumentCaptor<DataQuery> cap = ArgumentCaptor.forClass(DataQuery.class);
        verify(perfSheetDao).queryData(cap.capture());
        //全量取数（-1=无 LIMIT），门户卡自行截前 N 条，不被默认分页截断
        assertEquals(-1, cap.getValue().getPageSize());
        //2026-11-30 走查收紧：门户我的绩效卡只要本人考核表，下属复核行不进卡片
        StringBuilder joined = new StringBuilder();
        cap.getValue().getRules().forEach(r -> joined.append(r));
        String sql = joined.toString();
        assertTrue(sql.contains("A.OBJKEY = ?"));
        assertFalse(sql.contains("MGRKEY"));
    }
}
