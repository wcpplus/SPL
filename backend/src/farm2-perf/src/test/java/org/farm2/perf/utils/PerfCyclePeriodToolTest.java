package org.farm2.perf.utils;

import org.junit.jupiter.api.Test;
import org.farm2.perf.utils.PerfCyclePeriodTool.Period;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 自然周期工具黄金例（P4-F1-4，拍板命名口径见 P4-详设 §5.4）。
 * 重点：结束日归属、跨年锚、短月回退、ISO 周年周序。
 */
class PerfCyclePeriodToolTest {

    private static final LocalDate T = LocalDate.of(2026, 11, 4);//周三

    @Test
    void month_defaultAnchor_firstDay() {
        Period p = PerfCyclePeriodTool.resolve("1", null, T);
        assertEquals("20261101", p.beginDate());
        assertEquals("20261130", p.endDate());
        assertEquals("2026年11月考核", p.defaultName());
    }

    @Test
    void month_anchor5_beforeAnchorDay_belongsToPeriodEndingInNovember() {
        //11/4 早于锚点 11/5 → 落在结束日 11/4（11月）那期：10/5~11/4
        Period p = PerfCyclePeriodTool.resolve("1", "5", T);
        assertEquals("20261005", p.beginDate());
        assertEquals("20261104", p.endDate());
        assertEquals("2026年11月考核", p.defaultName());
    }

    @Test
    void month_anchor5_onAnchorDay_startsNewPeriod() {
        Period p = PerfCyclePeriodTool.resolve("1", "5", LocalDate.of(2026, 11, 5));
        assertEquals("20261105", p.beginDate());
        assertEquals("20261204", p.endDate());
        assertEquals("2026年12月考核", p.defaultName());
    }

    @Test
    void month_anchor31_shortMonthClampsToLastDay() {
        //3/15：3月锚点 3/31 未到，上一锚点=2/28（回退），下一锚点 3/31，期间 2/28~3/30
        Period p = PerfCyclePeriodTool.resolve("1", "31", LocalDate.of(2026, 3, 15));
        assertEquals("20260228", p.beginDate());
        assertEquals("20260330", p.endDate());
        assertEquals("2026年3月考核", p.defaultName());
    }

    @Test
    void week_defaultMonday_iso45() {
        //2026-11-04 周三；周一起算 11/2~11/8，ISO=2026-W45（与拍板预览一致）
        Period p = PerfCyclePeriodTool.resolve("0", null, T);
        assertEquals("20261102", p.beginDate());
        assertEquals("20261108", p.endDate());
        assertEquals("2026年第45周考核", p.defaultName());
    }

    @Test
    void week_anchorSunday() {
        //周日起算：11/1（周日）~11/7（周六）
        Period p = PerfCyclePeriodTool.resolve("0", "7", T);
        assertEquals("20261101", p.beginDate());
        assertEquals("20261107", p.endDate());
        assertEquals("2026年第45周考核", p.defaultName());
    }

    @Test
    void week_isoYearBoundary() {
        //2027-01-01 周五：周一起算期间 2026-12-28~2027-01-03，ISO 周年归属 2026-W53
        Period p = PerfCyclePeriodTool.resolve("0", "1", LocalDate.of(2027, 1, 1));
        assertEquals("20261228", p.beginDate());
        assertEquals("20270103", p.endDate());
        assertEquals("2026年第53周考核", p.defaultName());
    }

    @Test
    void quarter_defaultAnchor_q4() {
        Period p = PerfCyclePeriodTool.resolve("2", null, T);
        assertEquals("20261001", p.beginDate());
        assertEquals("20261231", p.endDate());
        assertEquals("2026年第四季度考核", p.defaultName());
    }

    @Test
    void quarter_customAnchor0215_crossYearNamedByEndDay() {
        //锚 2/15：序列 2/15、5/15、8/15、11/15；11/4 落在 8/15~11/14，结束月 11 月=Q4
        Period p = PerfCyclePeriodTool.resolve("2", "02-15", T);
        assertEquals("20260815", p.beginDate());
        assertEquals("20261114", p.endDate());
        assertEquals("2026年第四季度考核", p.defaultName());
    }

    @Test
    void halfYear_defaultAnchor_firstHalf() {
        Period p = PerfCyclePeriodTool.resolve("3", null, LocalDate.of(2026, 5, 10));
        assertEquals("20260101", p.beginDate());
        assertEquals("20260630", p.endDate());
        assertEquals("2026年上半年考核", p.defaultName());
    }

    @Test
    void year_anchor0701_periodEndingIn2026Named2026() {
        //财年口径：2025-07-01~2026-06-30 结束日在 2026 → 2026年度考核
        Period p = PerfCyclePeriodTool.resolve("4", "07-01", LocalDate.of(2026, 6, 15));
        assertEquals("20250701", p.beginDate());
        assertEquals("20260630", p.endDate());
        assertEquals("2026年度考核", p.defaultName());
    }

    @Test
    void year_anchor0701_firstDayOfNewFiscalYear() {
        Period p = PerfCyclePeriodTool.resolve("4", "07-01", LocalDate.of(2026, 7, 1));
        assertEquals("20260701", p.beginDate());
        assertEquals("20270630", p.endDate());
        assertEquals("2027年度考核", p.defaultName());
    }

    @Test
    void year_leapAnchor0229_clampsInNonLeapYear() {
        //闰日锚点：平年回退 2/28；2025-03-01 落在 2025-02-28~2026-02-27
        Period p = PerfCyclePeriodTool.resolve("4", "02-29", LocalDate.of(2025, 3, 1));
        assertEquals("20250228", p.beginDate());
        assertEquals("20260227", p.endDate());
        assertEquals("2026年度考核", p.defaultName());
    }

    @Test
    void irregular_returnsNullAndSuggestsName() {
        assertNull(PerfCyclePeriodTool.resolve("5", null, T));
        assertEquals("汇川考核-20261104",
                PerfCyclePeriodTool.irregularSuggestName("汇川", T));
    }

    @Test
    void restartSuffix() {
        assertEquals("2026年度考核", PerfCyclePeriodTool.restartName("2026年度考核", 0));
        assertEquals("2026年度考核-重启2", PerfCyclePeriodTool.restartName("2026年度考核", 1));
        assertEquals("2026年度考核-重启3", PerfCyclePeriodTool.restartName("2026年度考核", 2));
    }

    @Test
    void nullDefense() {
        assertThrows(IllegalArgumentException.class, () -> PerfCyclePeriodTool.resolve("1", null, null));
        assertThrows(IllegalArgumentException.class,
                () -> PerfCyclePeriodTool.irregularSuggestName("项目", null));
        assertEquals("未知", PerfCyclePeriodTool.cycleTypeLabel(null));
    }

    @Test
    void illegalTypeAndAnchor() {
        assertThrows(IllegalArgumentException.class,
                () -> PerfCyclePeriodTool.resolve("9", null, T));
        assertThrows(IllegalArgumentException.class,
                () -> PerfCyclePeriodTool.resolve("0", "8", T));
        assertThrows(IllegalArgumentException.class,
                () -> PerfCyclePeriodTool.resolve("1", "0", T));
        assertThrows(IllegalArgumentException.class,
                () -> PerfCyclePeriodTool.resolve("2", "13-01", T));
    }
}
