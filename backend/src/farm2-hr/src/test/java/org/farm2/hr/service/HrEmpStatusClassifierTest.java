package org.farm2.hr.service;

import org.farm2.hr.dao.HrEmpLifecycleDao;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.luser.service.LocalUserServiceInter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

/**
 * 任职状态单点分类器单测：事件优先、正式推定、未入职差集、入职日取 EVENT=1 而非最新事件日期。
 */
@ExtendWith(MockitoExtension.class)
class HrEmpStatusClassifierTest {

    @Mock
    private LocalUserServiceInter localUserService;
    @Mock
    private HrEmpPositionDao hrEmpPositionDao;
    @Mock
    private HrEmpLifecycleDao hrEmpLifecycleDao;
    @Mock
    private HrEmpLifecycleServiceInter hrEmpLifecycleService;

    @InjectMocks
    private HrEmpStatusClassifier classifier;

    /**
     * 测试数据：
     * u1 事件1 试用；u2 事件2 正式；u3 离职；u4 退休；
     * u5 无事件有主岗（正式推定）；u6 无事件无主岗（未入职）；
     * u7 已转正，states 行 EVENTDATE=转正日 20260301，入职日（EVENT=1）=20260101。
     * 全集不含 t9（TYPE=9 接口账号在 auth SQL 层已排除）。
     */
    private HrEmpStatusClassifier.Snapshot loadSample() {
        when(localUserService.findActiveLoginnames()).thenReturn(
                List.of("u1", "u2", "u3", "u4", "u5", "u6", "u7"));
        when(hrEmpLifecycleService.getCurrentStates(anyList())).thenReturn(List.of(
                Map.of("USERKEY", "u1", "STATUSCODE", "1", "EVENTDATE", "20260101"),
                Map.of("USERKEY", "u2", "STATUSCODE", "2", "EVENTDATE", "20260401"),
                Map.of("USERKEY", "u3", "STATUSCODE", "3", "EVENTDATE", "20260501"),
                Map.of("USERKEY", "u4", "STATUSCODE", "4", "EVENTDATE", "20260601"),
                Map.of("USERKEY", "u7", "STATUSCODE", "2", "EVENTDATE", "20260301")));
        when(hrEmpPositionDao.findCurrentMainUserKeys()).thenReturn(
                List.of("u1", "u2", "u5", "u7"));
        when(hrEmpLifecycleDao.findActiveOnboardDates()).thenReturn(List.of(
                Map.of("USERKEY", "u1", "EVENTDATE", "20260101"),
                Map.of("USERKEY", "u2", "EVENTDATE", "20260115"),
                Map.of("USERKEY", "u7", "EVENTDATE", "20260101")));
        return classifier.load();
    }

    @Test
    void 事件码映射_1试用2正式3离职4退休() {
        HrEmpStatusClassifier.Snapshot snap = loadSample();
        assertEquals("1", snap.statusCodes().get("u1"));
        assertEquals("2", snap.statusCodes().get("u2"));
        assertEquals("3", snap.statusCodes().get("u3"));
        assertEquals("4", snap.statusCodes().get("u4"));
        assertFalse(snap.inferredKeys().contains("u2"));
    }

    @Test
    void 无事件有主岗_正式推定() {
        HrEmpStatusClassifier.Snapshot snap = loadSample();
        assertEquals("2", snap.statusCodes().get("u5"));
        assertTrue(snap.inferredKeys().contains("u5"));
    }

    @Test
    void 无事件无主岗_未入职_按0差集得到() {
        HrEmpStatusClassifier.Snapshot snap = loadSample();
        assertFalse(snap.statusCodes().containsKey("u6"), "未入职不进状态 map");
        assertEquals(Set.of("u6"), snap.userkeysByStatuses(Set.of("0")));
    }

    @Test
    void 状态多选取并集() {
        HrEmpStatusClassifier.Snapshot snap = loadSample();
        assertEquals(Set.of("u1", "u2", "u5", "u7"), snap.userkeysByStatuses(Set.of("1", "2")));
        assertEquals(Set.of("u3", "u4"), snap.userkeysByStatuses(Set.of("3", "4")));
        assertEquals(Set.of("u1", "u2", "u3", "u4", "u5", "u6", "u7"),
                snap.userkeysByStatuses(Set.of("0", "1", "2", "3", "4")));
    }

    @Test
    void 入职日取EVENT1_不是states的最新事件日期() {
        HrEmpStatusClassifier.Snapshot snap = loadSample();
        //u7 已转正：states.EVENTDATE=20260301（转正日），ENTRYDATE 必须是入职日 20260101
        assertEquals("20260101", snap.entryDates().get("u7"));
    }

    @Test
    void 入职日期区间含边界() {
        HrEmpStatusClassifier.Snapshot snap = loadSample();
        //from 20260115：仅 u2（20260115），u1/u7（20260101）排除，无入职日者不命中
        assertEquals(Set.of("u2"), snap.userkeysByEntryDate("20260115", null));
        //to 20260101：u1/u7 命中（含边界）
        assertEquals(Set.of("u1", "u7"), snap.userkeysByEntryDate(null, "20260101"));
        //闭区间
        assertEquals(Set.of("u2"), snap.userkeysByEntryDate("20260110", "20260201"));
    }

    @Test
    void 接口账号TYPE9不在全集_任何分类都查不到() {
        HrEmpStatusClassifier.Snapshot snap = loadSample();
        assertFalse(snap.universe().contains("t9"));
        assertFalse(snap.statusCodes().containsKey("t9"));
        assertFalse(snap.userkeysByStatuses(Set.of("0", "1", "2", "3", "4")).contains("t9"));
    }

    @Test
    void 管理员账号不入未入职差集_但仍保留在全集() {
        //admin1=TYPE='3' 管理员（如 sysadmin）：无事件无主岗，天然落未入职差集，须被单点排除；
        //u6 是同条件普通账号，仍正常进未入职。管理员不挪出 universe（绩效在册判断口径不变）。
        when(localUserService.findActiveLoginnames()).thenReturn(List.of("u6", "admin1"));
        when(hrEmpLifecycleService.getCurrentStates(anyList())).thenReturn(List.of());
        when(hrEmpPositionDao.findCurrentMainUserKeys()).thenReturn(List.of());
        when(hrEmpLifecycleDao.findActiveOnboardDates()).thenReturn(List.of());
        when(localUserService.findAdminLoginnames()).thenReturn(List.of("admin1"));

        HrEmpStatusClassifier.Snapshot snap = classifier.load();

        assertTrue(snap.universe().contains("admin1"), "管理员仍在账号全集，universe 口径不动");
        assertTrue(snap.adminKeys().contains("admin1"));
        assertFalse(snap.statusCodes().containsKey("admin1"), "管理员无状态码，不进状态 map");
        assertEquals(Set.of("u6"), snap.userkeysByStatuses(Set.of("0")),
                "未入职差集只剩普通账号 u6，管理员被排除");
        assertFalse(snap.userkeysByStatuses(Set.of("0", "1", "2", "3", "4")).contains("admin1"),
                "全状态并集也查不到管理员");
    }
}
