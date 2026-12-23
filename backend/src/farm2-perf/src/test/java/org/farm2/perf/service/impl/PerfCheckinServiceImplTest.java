package org.farm2.perf.service.impl;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.dao.PerfCheckinDao;
import org.farm2.perf.domain.PerfCheckin;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.process.CheckinSaveDto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F4 check-in 服务单测（D-86/D-90）：硬校矩阵归 {@link PerfProcessGuardTest}，
 * 本类聚焦三读路径编排、字段归一、创建人条与进度清空专用 SQL。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfCheckinServiceImplTest {

    private static final String LOGIN = "emp1";
    private static final String SHEET_ID = "s1";
    private static final String CYCLE_ID = "c1";
    private static final String ETASK_ID = "t1";

    @Mock
    private PerfCheckinDao checkinDao;
    @Mock
    private PerfProcessGuard guard;

    private PerfCheckinServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PerfCheckinServiceImpl(checkinDao, guard);
        FarmUserContext user = new FarmUserContext();
        user.setLoginname(LOGIN);
        user.setName("员工甲");
        user.setType("1");
        FarmUserContextLoader.put(user);

        when(guard.requireActiveSheet(anyString())).thenAnswer(inv -> sheet(inv.getArgument(0)));
        when(guard.requireViewEtask(anyString(), eq(LOGIN))).thenAnswer(inv -> etask(inv.getArgument(0)));
        when(guard.requireWritableCycle(any())).thenReturn(cycle());
        //日期校验公共件在 PerfProcessGuardTest 专测；本类模拟"空白→当天、非空→透传"，聚焦编排
        when(guard.normalizeDateInCycle(any(), any())).thenAnswer(inv -> {
            String d = inv.getArgument(0);
            return (d == null || d.isBlank()) ? "20261116" : d.trim();
        });
    }

    private org.farm2.perf.domain.PerfCycle cycle() {
        org.farm2.perf.domain.PerfCycle c = new org.farm2.perf.domain.PerfCycle();
        c.setId(CYCLE_ID);
        c.setState("1");
        c.setCstate("3");
        c.setBegindate("20260101");
        c.setEnddate("20261231");
        return c;
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfSheet sheet(String id) {
        PerfSheet s = new PerfSheet();
        s.setId(id);
        s.setState("1");
        s.setObjkey(LOGIN);
        s.setCycleid(CYCLE_ID);
        s.setSstate("2");
        return s;
    }

    private PerfEtask etask(String id) {
        PerfEtask t = new PerfEtask();
        t.setId(id);
        t.setState("1");
        t.setRaterkey(LOGIN);
        t.setAnonymous("0");
        t.setSheetid(SHEET_ID);
        return t;
    }

    private CheckinSaveDto dto(BigDecimal progress, String riskflag, String content) {
        CheckinSaveDto d = new CheckinSaveDto();
        d.setSheetId(SHEET_ID);
        d.setProgress(progress);
        d.setRiskflag(riskflag);
        d.setContent(content);
        return d;
    }

    private CheckinSaveDto dtoWithDate(String checkdate, BigDecimal progress, String riskflag, String content) {
        CheckinSaveDto d = dto(progress, riskflag, content);
        d.setCheckdate(checkdate);
        return d;
    }

    private PerfCheckin existing(String id, String creator) {
        PerfCheckin c = new PerfCheckin();
        c.setId(id);
        c.setState("1");
        c.setCuserkey(creator);
        c.setSheetid(SHEET_ID);
        c.setCycleid(CYCLE_ID);
        c.setContent("旧内容");
        return c;
    }

    /*--------------------------------- 读路径 ---------------------------------*/

    @Test
    void listMine_goThroughOwnerGuardThenDao() {
        List<PerfCheckin> rows = List.of(new PerfCheckin());
        when(checkinDao.listBySheet(SHEET_ID)).thenReturn(rows);

        assertEquals(rows, service.listMine(SHEET_ID, LOGIN));
        verify(guard).requireActiveSheet(SHEET_ID);
        verify(guard).requireOwned(any(PerfSheet.class), eq(LOGIN));
    }

    @Test
    void listForView_goThroughEtaskGuardThenDao() {
        List<PerfCheckin> rows = List.of(new PerfCheckin());
        when(checkinDao.listBySheet(SHEET_ID)).thenReturn(rows);

        assertEquals(rows, service.listForView(ETASK_ID, LOGIN));
        verify(guard).requireViewEtask(ETASK_ID, LOGIN);
    }

    @Test
    void listForAdmin_neverChecksOwnership() {
        List<PerfCheckin> rows = List.of(new PerfCheckin());
        when(checkinDao.listBySheet(SHEET_ID)).thenReturn(rows);

        assertEquals(rows, service.listForAdmin(SHEET_ID));
        //L5：管理员端点禁止属主条
        verify(guard, never()).requireOwned(any(), anyString());
    }

    /*--------------------------------- create ---------------------------------*/

    @Test
    void create_happyPath_fillsGuardFieldsAndPersists() {
        String id = service.create(dtoWithDate("20260615", new BigDecimal("30.5"), "1", "  本周推进顺利  "), LOGIN);

        ArgumentCaptor<PerfCheckin> captor = ArgumentCaptor.forClass(PerfCheckin.class);
        verify(checkinDao).insert(captor.capture());
        PerfCheckin saved = captor.getValue();
        assertNotNull(id);
        assertEquals(id, saved.getId());
        assertEquals(CYCLE_ID, saved.getCycleid(), "cycleid 必须由 sheet 反查");
        assertEquals(SHEET_ID, saved.getSheetid());
        assertEquals(PerfProcessConstants.NONE, saved.getTargetid(), "D-90：v1 恒 NONE");
        assertEquals("20260615", saved.getCheckdate(), "业务日期必须落库");
        assertEquals("1", saved.getRiskflag());
        assertEquals("本周推进顺利", saved.getContent(), "内容必须 trim");
        assertEquals(0, new BigDecimal("30.5").compareTo(saved.getProgress()));
        assertEquals(LOGIN, saved.getCuserkey());
        assertEquals("1", saved.getState());
        verify(guard).requireWritableCycle(any(PerfSheet.class));
    }

    @Test
    void create_blankDateDefaultsToTodayViaGuard() {
        //空白日期由 guard 归一为当天（本 mock 固定 20261116），实体不落 null
        service.create(dtoWithDate("  ", null, "0", "内容"), LOGIN);

        ArgumentCaptor<PerfCheckin> captor = ArgumentCaptor.forClass(PerfCheckin.class);
        verify(checkinDao).insert(captor.capture());
        assertEquals("20261116", captor.getValue().getCheckdate());
    }

    @Test
    void update_persistsCheckdate() {
        when(checkinDao.findById("k1")).thenReturn(existing("k1", LOGIN));

        service.update("k1", dtoWithDate("20260801", null, "0", "新内容"), LOGIN);

        ArgumentCaptor<PerfCheckin> captor = ArgumentCaptor.forClass(PerfCheckin.class);
        verify(checkinDao).update(captor.capture());
        assertEquals("20260801", captor.getValue().getCheckdate());
    }

    @Test
    void create_blankRiskflagDefaultsToZero() {
        service.create(dto(null, "  ", "内容"), LOGIN);

        ArgumentCaptor<PerfCheckin> captor = ArgumentCaptor.forClass(PerfCheckin.class);
        verify(checkinDao).insert(captor.capture());
        assertEquals(PerfProcessConstants.RISK_NO, captor.getValue().getRiskflag());
        assertNull(captor.getValue().getProgress(), "progress 允许为 null");
    }

    @Test
    void create_rejectsBlankOrTooLongContent() {
        RuntimeException blank = assertThrows(RuntimeException.class,
                () -> service.create(dto(null, "0", "   "), LOGIN));
        assertTrue(blank.getMessage().contains("不能为空"));

        String tooLong = "x".repeat(PerfProcessConstants.CONTENT_MAX_LEN + 1);
        RuntimeException longEx = assertThrows(RuntimeException.class,
                () -> service.create(dto(null, "0", tooLong), LOGIN));
        assertTrue(longEx.getMessage().contains("1024"));
        verify(checkinDao, never()).insert(any());
    }

    @Test
    void create_rejectsProgressOutOfRange() {
        assertThrows(RuntimeException.class,
                () -> service.create(dto(new BigDecimal("-0.01"), "0", "内容"), LOGIN));
        assertThrows(RuntimeException.class,
                () -> service.create(dto(new BigDecimal("100.01"), "0", "内容"), LOGIN));
        verify(checkinDao, never()).insert(any());
    }

    @Test
    void create_rejectsIllegalRiskflag() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.create(dto(null, "3", "内容"), LOGIN));
        assertTrue(ex.getMessage().contains("风险标记非法"));
    }

    @Test
    void create_guardFailureAbortsInsert() {
        doThrow(new RuntimeException("只能操作本人考核表的过程沟通"))
                .when(guard).requireOwned(any(), eq(LOGIN));

        assertThrows(RuntimeException.class,
                () -> service.create(dto(null, "0", "内容"), LOGIN));
        verify(checkinDao, never()).insert(any());
    }

    /*--------------------------------- update ---------------------------------*/

    @Test
    void update_happyPathAndNullProgressTriggersClearSql() {
        when(checkinDao.findById("k1")).thenReturn(existing("k1", LOGIN));

        service.update("k1", dto(null, "0", "新内容"), LOGIN);

        verify(checkinDao).update(any(PerfCheckin.class));
        //progress=null：通用 update 跳 null 列后，必须补专用 SET NULL 语句
        verify(checkinDao).clearProgress("k1");
    }

    @Test
    void update_withProgressDoesNotCallClearSql() {
        when(checkinDao.findById("k1")).thenReturn(existing("k1", LOGIN));

        service.update("k1", dto(new BigDecimal("80"), "0", "新内容"), LOGIN);

        verify(checkinDao).update(any(PerfCheckin.class));
        verify(checkinDao, never()).clearProgress(anyString());
    }

    @Test
    void update_rejectsNonCreator() {
        when(checkinDao.findById("k1")).thenReturn(existing("k1", "otherPerson"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.update("k1", dto(null, "0", "新内容"), LOGIN));
        assertTrue(ex.getMessage().contains("本人登记"));
        verify(checkinDao, never()).update(any());
    }

    @Test
    void update_rejectsMissingRecord() {
        when(checkinDao.findById("gone")).thenReturn(null);
        assertThrows(RuntimeException.class,
                () -> service.update("gone", dto(null, "0", "内容"), LOGIN));
    }

    /*--------------------------------- delete ---------------------------------*/

    @Test
    void delete_happyPathPhysicallyRemoves() {
        when(checkinDao.findById("k1")).thenReturn(existing("k1", LOGIN));

        service.delete("k1", LOGIN);

        verify(checkinDao).deleteById("k1");
    }

    @Test
    void delete_rejectsNonCreatorAndMissingRecord() {
        when(checkinDao.findById("k1")).thenReturn(existing("k1", "otherPerson"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.delete("k1", LOGIN));
        assertTrue(ex.getMessage().contains("本人登记"));
        verify(checkinDao, never()).deleteById(anyString());

        when(checkinDao.findById("gone")).thenReturn(null);
        assertThrows(RuntimeException.class,
                () -> service.delete("gone", LOGIN));
    }
}
