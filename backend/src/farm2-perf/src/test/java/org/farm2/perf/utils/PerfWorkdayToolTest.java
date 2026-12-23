package org.farm2.perf.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 工作日推算黄金例（F1b D-72）：只跳周六日、不认法定节假日。
 * 日历锚点：2026-11-14=周六、11-16=周一、12-31=周四。
 */
class PerfWorkdayToolTest {

    @Test
    void zero_returnsBaseDayEvenOnWeekend() {
        assertEquals("20261116", PerfWorkdayTool.plusWorkdays("20261116", 0));
        //0 步不跳周末，基准日原样返回（语义=期限 0 当天截止）
        assertEquals("20261114", PerfWorkdayTool.plusWorkdays("20261114", 0));
    }

    @Test
    void plusOne_weekdayNextDay() {
        //周一→周二
        assertEquals("20261117", PerfWorkdayTool.plusWorkdays("20261116", 1));
    }

    @Test
    void plusFive_crossOneWeekend() {
        //周一 +5 工作日：周二1/周三2/周四3/周五4/下周一5
        assertEquals("20261123", PerfWorkdayTool.plusWorkdays("20261116", 5));
    }

    @Test
    void plusTen_crossTwoWeeks() {
        assertEquals("20261130", PerfWorkdayTool.plusWorkdays("20261116", 10));
    }

    @Test
    void minusOne_backToPreviousFriday() {
        //周一 -1：落周日→回退同周周五
        assertEquals("20261113", PerfWorkdayTool.plusWorkdays("20261116", -1));
    }

    @Test
    void minusTwo_weekdayWalk() {
        //周一 -2：周五1、周四2
        assertEquals("20261112", PerfWorkdayTool.plusWorkdays("20261116", -2));
    }

    @Test
    void plusThree_crossYearEndAndNewYearHolidayWeekend() {
        //2026-12-31 周四 +3：2027-01-01 周五1、01-04 周一2（跳周六日）、01-05 周二3
        assertEquals("20270105", PerfWorkdayTool.plusWorkdays("20261231", 3));
    }

    @Test
    void weekendBase_everyStepLandsOnWorkday() {
        //周六 +1：周日→周一
        assertEquals("20261116", PerfWorkdayTool.plusWorkdays("20261114", 1));
        //周六 -1：落周五
        assertEquals("20261113", PerfWorkdayTool.plusWorkdays("20261114", -1));
    }

    @Test
    void illegalInput_throwsWithChineseMessage() {
        assertThrows(IllegalArgumentException.class, () -> PerfWorkdayTool.plusWorkdays("2026-11-16", 1));
        assertThrows(IllegalArgumentException.class, () -> PerfWorkdayTool.plusWorkdays("  ", 1));
    }
}
