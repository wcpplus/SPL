package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfEtaskDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfSheet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * F4 过程数据硬校公共件单测：属主条、双白名单写门禁（审查 M1）、view 评价人+匿名双硬条。
 * check-in/keyevent 两族服务的状态矩阵集中在此，服务测试只验证编排透传。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfProcessGuardTest {

    private static final String LOGIN = "emp1";
    private static final String SHEET_ID = "s1";
    private static final String CYCLE_ID = "c1";

    @Mock
    private PerfSheetDao sheetDao;
    @Mock
    private PerfCycleDao cycleDao;
    @Mock
    private PerfEtaskDao etaskDao;

    private PerfProcessGuard guard;

    @BeforeEach
    void setUp() {
        guard = new PerfProcessGuard(sheetDao, cycleDao, etaskDao);
        when(cycleDao.lockById(org.mockito.ArgumentMatchers.anyString()))
                .thenAnswer(inv -> cycleDao.findById(inv.getArgument(0)));
    }

    private PerfSheet sheet(String objkey, String sstate) {
        PerfSheet s = new PerfSheet();
        s.setId(SHEET_ID);
        s.setState("1");
        s.setObjkey(objkey);
        s.setCycleid(CYCLE_ID);
        s.setSstate(sstate);
        return s;
    }

    private PerfCycle cycle(String cstate) {
        PerfCycle c = new PerfCycle();
        c.setId(CYCLE_ID);
        c.setState("1");
        c.setCstate(cstate);
        return c;
    }

    private PerfEtask etask(String raterkey, String anonymous) {
        PerfEtask t = new PerfEtask();
        t.setId("t1");
        t.setState("1");
        t.setRaterkey(raterkey);
        t.setAnonymous(anonymous);
        t.setSheetid(SHEET_ID);
        return t;
    }

    /*--------------------------------- 考核表有效性/属主 ---------------------------------*/

    @Test
    void requireActiveSheet_rejectsBlankMissingAndInactive() {
        assertThrows(RuntimeException.class, () -> guard.requireActiveSheet(" "));
        when(sheetDao.findById("gone")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> guard.requireActiveSheet("gone"));

        PerfSheet inactive = sheet(LOGIN, "2");
        inactive.setState("9");
        when(sheetDao.findById("s9")).thenReturn(inactive);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> guard.requireActiveSheet("s9"));
        assertTrue(ex.getMessage().contains("考核表不存在"));
    }

    @Test
    void requireActiveSheet_returnsActiveSheet() {
        when(sheetDao.findById(SHEET_ID)).thenReturn(sheet(LOGIN, "2"));
        assertEquals(SHEET_ID, guard.requireActiveSheet(SHEET_ID).getId());
    }

    @Test
    void requireOwned_rejectsNonOwner() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> guard.requireOwned(sheet(LOGIN, "2"), "intruder"));
        assertTrue(ex.getMessage().contains("本人考核表"));
    }

    /*--------------------------------- 双白名单写门禁 ---------------------------------*/

    @Test
    void requireWritable_passesAllWhitelistCombinations() {
        when(sheetDao.findById(SHEET_ID)).thenReturn(sheet(LOGIN, "1"));
        for (String cstate : PerfProcessConstants.WRITABLE_CSTATES) {
            when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle(cstate));
            for (String sstate : PerfProcessConstants.WRITABLE_SSTATES) {
                PerfSheet s = sheet(LOGIN, sstate);
                //白名单内任意组合都不抛
                guard.requireWritable(s);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "8"})
    void requireWritable_rejectsCycleOutsideWhitelist(String cstate) {
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle(cstate));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> guard.requireWritable(sheet(LOGIN, "2")));
        assertTrue(ex.getMessage().contains("周期状态"));
    }

    @Test
    void requireWritable_rejectsCalibratedAndExemptSheet() {
        when(cycleDao.findById(CYCLE_ID)).thenReturn(cycle("4"));
        //SSTATE=5 关窗定格（审查 M1 主防线，周期仍 CSTATE=4）
        RuntimeException ex5 = assertThrows(RuntimeException.class,
                () -> guard.requireWritable(sheet(LOGIN, "5")));
        assertTrue(ex5.getMessage().contains("考核表状态"));
        //SSTATE=9 特殊处理
        RuntimeException ex9 = assertThrows(RuntimeException.class,
                () -> guard.requireWritable(sheet(LOGIN, "9")));
        assertTrue(ex9.getMessage().contains("考核表状态"));
    }

    @Test
    void requireWritable_rejectsMissingCycle() {
        when(cycleDao.findById(CYCLE_ID)).thenReturn(null);
        assertThrows(RuntimeException.class,
                () -> guard.requireWritable(sheet(LOGIN, "2")));
    }

    /*--------------------------------- view 通道 ---------------------------------*/

    @Test
    void requireViewEtask_happyPath() {
        when(etaskDao.findById("t1")).thenReturn(etask(LOGIN, "0"));
        PerfEtask got = guard.requireViewEtask("t1", LOGIN);
        assertEquals(SHEET_ID, got.getSheetid());
    }

    @Test
    void requireViewEtask_rejectsBlankMissingAndInactive() {
        assertThrows(RuntimeException.class, () -> guard.requireViewEtask(" ", LOGIN));
        when(etaskDao.findById("gone")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> guard.requireViewEtask("gone", LOGIN));

        PerfEtask inactive = etask(LOGIN, "0");
        inactive.setState("9");
        when(etaskDao.findById("t9")).thenReturn(inactive);
        assertThrows(RuntimeException.class, () -> guard.requireViewEtask("t9", LOGIN));
    }

    @Test
    void requireViewEtask_rejectsAnonymousEvenForRater() {
        when(etaskDao.findById("t1")).thenReturn(etask(LOGIN, "1"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> guard.requireViewEtask("t1", LOGIN));
        assertTrue(ex.getMessage().contains("匿名"));
    }

    @Test
    void requireViewEtask_rejectsNonRater() {
        when(etaskDao.findById("t1")).thenReturn(etask("someoneElse", "0"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> guard.requireViewEtask("t1", LOGIN));
        assertTrue(ex.getMessage().contains("本人评价任务"));
    }

    /*--------------------------------- 业务日期归一/校验 ---------------------------------*/

    private PerfCycle datedCycle() {
        PerfCycle c = cycle("3");
        c.setBegindate("20260101");
        c.setEnddate("20261231");
        return c;
    }

    @Test
    void normalizeDate_blankDefaultsToToday() {
        String today = java.time.LocalDate.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"));
        assertEquals(today, guard.normalizeDateInCycle("  ", datedCycle()));
        assertEquals(today, guard.normalizeDateInCycle(null, datedCycle()));
    }

    @Test
    void normalizeDate_acceptsValidInRange() {
        assertEquals("20260615", guard.normalizeDateInCycle("20260615", datedCycle()));
        //边界日包含
        assertEquals("20260101", guard.normalizeDateInCycle("20260101", datedCycle()));
        assertEquals("20261231", guard.normalizeDateInCycle("20261231", datedCycle()));
    }

    @Test
    void normalizeDate_rejectsBadLengthAndFakeCalendarDate() {
        RuntimeException badLen = assertThrows(RuntimeException.class,
                () -> guard.normalizeDateInCycle("2026", datedCycle()));
        assertTrue(badLen.getMessage().contains("8 位"));
        //STRICT 模式：2026 年 2 月没有 30 号
        RuntimeException fake = assertThrows(RuntimeException.class,
                () -> guard.normalizeDateInCycle("20260230", datedCycle()));
        assertTrue(fake.getMessage().contains("合法日历日期"));
    }

    @Test
    void normalizeDate_rejectsOutsideCycleRange() {
        RuntimeException early = assertThrows(RuntimeException.class,
                () -> guard.normalizeDateInCycle("20251231", datedCycle()));
        assertTrue(early.getMessage().contains("周期开始日"));
        RuntimeException late = assertThrows(RuntimeException.class,
                () -> guard.normalizeDateInCycle("20270101", datedCycle()));
        assertTrue(late.getMessage().contains("周期结束日"));
    }
}
