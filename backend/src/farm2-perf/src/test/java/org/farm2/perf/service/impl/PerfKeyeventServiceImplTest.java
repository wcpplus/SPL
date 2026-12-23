package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfKeyeventType;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.dao.PerfKeyeventDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfKeyevent;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.process.KeyeventSaveDto;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F4 关键事件服务单测（D-87/D-89，审查 L1 审计方向）：
 * 枚举双校验、日历日严格解析、周期区间、只追加、删除 before 快照、view 硬条归 guard。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfKeyeventServiceImplTest {

    private static final String LOGIN = "mgr1";
    private static final String SHEET_ID = "s1";
    private static final String CYCLE_ID = "c1";
    private static final String ETASK_ID = "t1";

    @Mock
    private PerfKeyeventDao keyeventDao;
    @Mock
    private PerfProcessGuard guard;
    @Mock
    private PerfAuditServiceInter auditService;

    private PerfKeyeventServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PerfKeyeventServiceImpl(keyeventDao, guard, auditService);
        when(guard.requireActiveSheet(anyString())).thenAnswer(inv -> sheet(inv.getArgument(0)));
        when(guard.requireWritableCycle(any())).thenReturn(cycle());
        when(guard.requireViewEtask(anyString(), eq(LOGIN))).thenAnswer(inv -> etask(inv.getArgument(0)));
        //日期校验归 PerfProcessGuardTest，本类透传
        when(guard.normalizeDateInCycle(any(), any())).thenAnswer(inv -> inv.getArgument(0));
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfSheet sheet(String id) {
        PerfSheet s = new PerfSheet();
        s.setId(id);
        s.setState("1");
        s.setObjkey("emp1");
        s.setCycleid(CYCLE_ID);
        s.setSstate("2");
        return s;
    }

    private PerfCycle cycle() {
        PerfCycle c = new PerfCycle();
        c.setId(CYCLE_ID);
        c.setState("1");
        c.setCstate("3");
        c.setBegindate("20260101");
        c.setEnddate("20261231");
        return c;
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

    private KeyeventSaveDto dto(String eventtype, String polarity, String eventdate,
                                Integer level, String content) {
        KeyeventSaveDto d = new KeyeventSaveDto();
        d.setSheetId(SHEET_ID);
        d.setEventtype(eventtype);
        d.setPolarity(polarity);
        d.setEventdate(eventdate);
        d.setEventlevel(level);
        d.setContent(content);
        return d;
    }

    private PerfKeyevent existing(String id) {
        PerfKeyevent e = new PerfKeyevent();
        e.setId(id);
        e.setState("1");
        e.setCycleid(CYCLE_ID);
        e.setSheetid(SHEET_ID);
        e.setEventdate("20260601");
        e.setPolarity("2");
        e.setEventtype("PUNISH");
        e.setEventkey(PerfProcessConstants.NONE);
        e.setEventlevel(3);
        e.setContent("旧事件");
        e.setCuserkey("mgr0");
        return e;
    }

    /*--------------------------------- 读路径 ---------------------------------*/

    @Test
    void listForView_goThroughEtaskGuardThenDao() {
        List<PerfKeyevent> rows = List.of(new PerfKeyevent());
        when(keyeventDao.listBySheetId(SHEET_ID)).thenReturn(rows);

        assertEquals(rows, service.listForView(ETASK_ID, LOGIN));
        verify(guard).requireViewEtask(ETASK_ID, LOGIN);
    }

    @Test
    void listForAdmin_goThroughActiveSheetWithoutOwnership() {
        List<PerfKeyevent> rows = List.of(new PerfKeyevent());
        when(keyeventDao.listBySheetId(SHEET_ID)).thenReturn(rows);

        assertEquals(rows, service.listForAdmin(SHEET_ID));
        verify(guard).requireActiveSheet(SHEET_ID);
    }

    /*--------------------------------- create ---------------------------------*/

    @Test
    void create_happyPath_persistsAndAuditsAfterSnapshot() {
        String id = service.create(dto("PUNISH", "2", "20260615", 3, "  重大失误  "), LOGIN);

        ArgumentCaptor<PerfKeyevent> captor = ArgumentCaptor.forClass(PerfKeyevent.class);
        verify(keyeventDao).insert(captor.capture());
        PerfKeyevent saved = captor.getValue();
        assertNotNull(id);
        assertEquals(id, saved.getId());
        assertEquals(CYCLE_ID, saved.getCycleid());
        assertEquals(SHEET_ID, saved.getSheetid());
        assertEquals("20260615", saved.getEventdate());
        assertEquals("2", saved.getPolarity());
        assertEquals("PUNISH", saved.getEventtype());
        assertEquals(PerfProcessConstants.NONE, saved.getEventkey(), "v1 恒 NONE");
        assertEquals(3, saved.getEventlevel());
        assertEquals("重大失误", saved.getContent(), "内容必须 trim");
        assertEquals("1", saved.getState());

        //审查 L1：ADD 走 after 全字段快照、before=null
        verify(auditService).append(eq("SHEET"), eq(SHEET_ID), eq("KEYEVENT_ADD"),
                isNull(), anyMap(), isNull());
    }

    @Test
    void create_blankTypeDefaultsToNoneAndBlankLevelDefaultsToOne() {
        service.create(dto("  ", "1", "20260101", null, "普通功过一条"), LOGIN);

        ArgumentCaptor<PerfKeyevent> captor = ArgumentCaptor.forClass(PerfKeyevent.class);
        verify(keyeventDao).insert(captor.capture());
        assertEquals(PerfKeyeventType.NONE.getCode(), captor.getValue().getEventtype());
        assertEquals(PerfProcessConstants.EVENT_LEVEL_DEFAULT, captor.getValue().getEventlevel());
    }

    @Test
    void create_rejectsIllegalEventType() {
        //小写（正则挡）、合规但未发布码（枚举挡）
        assertThrows(RuntimeException.class,
                () -> service.create(dto("punish", "2", "20260615", 1, "内容"), LOGIN));
        assertThrows(RuntimeException.class,
                () -> service.create(dto("LATE", "2", "20260615", 1, "内容"), LOGIN));
        verify(keyeventDao, never()).insert(any());
        verify(auditService, never()).append(anyString(), anyString(), anyString(),
                any(), any(), any());
    }

    @Test
    void create_rejectsMissingOrIllegalPolarity() {
        assertThrows(RuntimeException.class,
                () -> service.create(dto("PRAISE", null, "20260615", 1, "内容"), LOGIN));
        assertThrows(RuntimeException.class,
                () -> service.create(dto("PRAISE", "3", "20260615", 1, "内容"), LOGIN));
        verify(keyeventDao, never()).insert(any());
    }

    @Test
    void create_rejectsBlankEventDateBeforeGuard() {
        //事件发生日必填（check-in 才允许空白默认当天）；伪日历/非 8 位的严格校验归 PerfProcessGuardTest
        RuntimeException blank = assertThrows(RuntimeException.class,
                () -> service.create(dto("PRAISE", "1", "  ", 1, "内容"), LOGIN));
        assertTrue(blank.getMessage().contains("事件发生日不能为空"));
        assertThrows(RuntimeException.class,
                () -> service.create(dto("PRAISE", "1", null, 1, "内容"), LOGIN));
        verify(keyeventDao, never()).insert(any());
    }

    @Test
    void create_delegatesDateValidationToGuard() {
        service.create(dto("PRAISE", "1", "20260615", 1, "内容"), LOGIN);
        //严格日历+周期区间收口在 guard，service 必须把原始日期与门禁周期传过去
        verify(guard).normalizeDateInCycle(eq("20260615"), any());
    }

    @Test
    void create_rejectsLevelOutOfRangeAndBadContent() {
        assertThrows(RuntimeException.class,
                () -> service.create(dto("PRAISE", "1", "20260615", 0, "内容"), LOGIN));
        assertThrows(RuntimeException.class,
                () -> service.create(dto("PRAISE", "1", "20260615", 10, "内容"), LOGIN));
        assertThrows(RuntimeException.class,
                () -> service.create(dto("PRAISE", "1", "20260615", 1, "  "), LOGIN));
        String tooLong = "x".repeat(PerfProcessConstants.CONTENT_MAX_LEN + 1);
        assertThrows(RuntimeException.class,
                () -> service.create(dto("PRAISE", "1", "20260615", 1, tooLong), LOGIN));
        verify(keyeventDao, never()).insert(any());
    }

    @Test
    void create_guardFailureAbortsEverything() {
        doThrow(new RuntimeException("当前考核表状态不允许登记过程数据（已定格或特殊处理的表只读）"))
                .when(guard).requireWritableCycle(any());

        assertThrows(RuntimeException.class,
                () -> service.create(dto("PRAISE", "1", "20260615", 1, "内容"), LOGIN));
        verify(keyeventDao, never()).insert(any());
        verify(auditService, never()).append(anyString(), anyString(), anyString(),
                any(), any(), any());
    }

    /*--------------------------------- delete ---------------------------------*/

    @Test
    void delete_physicallyRemovesWithBeforeSnapshotAudit() {
        when(keyeventDao.findById("k1")).thenReturn(existing("k1"));

        service.delete("k1", LOGIN);

        verify(keyeventDao).deleteById("k1");
        //审查 L1：物理删 before=全字段快照（含事件 id）、after=null
        verify(auditService).append(eq("SHEET"), eq(SHEET_ID), eq("KEYEVENT_DELETE"),
                anyMap(), isNull(), isNull());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> beforeCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditService).append(eq("SHEET"), eq(SHEET_ID), eq("KEYEVENT_DELETE"),
                beforeCaptor.capture(), isNull(), isNull());
        assertEquals("k1", beforeCaptor.getValue().get("id"));
        assertEquals("PUNISH", beforeCaptor.getValue().get("eventtype"));
    }

    @Test
    void delete_rejectsMissingRecord() {
        when(keyeventDao.findById("gone")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.delete("gone", LOGIN));
        verify(keyeventDao, never()).deleteById(anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(),
                any(), any(), any());
    }

    @Test
    void delete_guardFailureAbortsDeleteAndAudit() {
        when(keyeventDao.findById("k1")).thenReturn(existing("k1"));
        doThrow(new RuntimeException("当前考核周期状态不允许登记过程数据（仅确认中/待开窗/评价中可写）"))
                .when(guard).requireWritableCycle(any());

        assertThrows(RuntimeException.class, () -> service.delete("k1", LOGIN));
        verify(keyeventDao, never()).deleteById(anyString());
        verify(auditService, never()).append(anyString(), anyString(), anyString(),
                any(), any(), any());
    }

    /*--------------------------------- update（KEYEVENT_EDIT 双快照） ---------------------------------*/

    @Test
    void update_happyPath_persistsAndAuditsBeforeAfter() {
        when(keyeventDao.findById("k1")).thenReturn(existing("k1"));

        service.update("k1", dto("PRAISE", "1", "20260801", 5, "改后内容"), LOGIN);

        ArgumentCaptor<PerfKeyevent> captor = ArgumentCaptor.forClass(PerfKeyevent.class);
        verify(keyeventDao).update(captor.capture());
        PerfKeyevent patch = captor.getValue();
        assertEquals("k1", patch.getId());
        assertEquals("20260801", patch.getEventdate());
        assertEquals("1", patch.getPolarity());
        assertEquals("PRAISE", patch.getEventtype());
        assertEquals(5, patch.getEventlevel());
        assertEquals("改后内容", patch.getContent());
        //不可变字段不带进更新
        assertNull(patch.getCycleid());
        assertNull(patch.getSheetid());
        assertNull(patch.getEventkey());

        //KEYEVENT_EDIT：before+after 双快照都非空
        verify(auditService).append(eq("SHEET"), eq(SHEET_ID), eq("KEYEVENT_EDIT"),
                anyMap(), anyMap(), isNull());
    }

    @Test
    void update_rejectsMissingRecord() {
        when(keyeventDao.findById("gone")).thenReturn(null);
        assertThrows(RuntimeException.class,
                () -> service.update("gone", dto("PRAISE", "1", "20260801", 1, "x"), LOGIN));
        verify(keyeventDao, never()).update(any());
        verify(auditService, never()).append(anyString(), anyString(), anyString(),
                any(), any(), any());
    }

    @Test
    void update_rejectsBlankDateAndBadLevel() {
        when(keyeventDao.findById("k1")).thenReturn(existing("k1"));
        assertThrows(RuntimeException.class,
                () -> service.update("k1", dto("PRAISE", "1", " ", 1, "x"), LOGIN));
        assertThrows(RuntimeException.class,
                () -> service.update("k1", dto("PRAISE", "1", "20260801", 0, "x"), LOGIN));
        verify(keyeventDao, never()).update(any());
    }

    @Test
    void update_guardFailureAbortsUpdateAndAudit() {
        when(keyeventDao.findById("k1")).thenReturn(existing("k1"));
        doThrow(new RuntimeException("当前考核表状态不允许登记过程数据（已定格或特殊处理的表只读）"))
                .when(guard).requireWritableCycle(any());

        assertThrows(RuntimeException.class,
                () -> service.update("k1", dto("PRAISE", "1", "20260801", 1, "x"), LOGIN));
        verify(keyeventDao, never()).update(any());
        verify(auditService, never()).append(anyString(), anyString(), anyString(),
                any(), any(), any());
    }
}
