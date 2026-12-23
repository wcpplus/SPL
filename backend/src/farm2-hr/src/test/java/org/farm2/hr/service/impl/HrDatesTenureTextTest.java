package org.farm2.hr.service.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * HrDates.tenureText 司龄纯函数（v0.18.0 门户头卡口径）：
 * 简化显示 + 月末补偿 + 非法入参 fail-fast。
 */
class HrDatesTenureTextTest {

    @Test
    void sameDayIsUnderOneMonth() {
        assertEquals("不足1个月", HrDates.tenureText("20261001", "20261013"));
    }

    @Test
    void monthEndCompensation() {
        //01-31 入职到 02-28（2 月没有 31 日）：不足整月
        assertEquals("不足1个月", HrDates.tenureText("20240131", "20240228"));
        //01-31 入职到 03-30：只满 1 个整月（第二个满月点是 03-31）
        assertEquals("1个月", HrDates.tenureText("20240131", "20240330"));
        //01-31 入职到 03-31：整 2 个月
        assertEquals("2个月", HrDates.tenureText("20240131", "20240331"));
    }

    @Test
    void wholeYearsShownWithoutMonths() {
        //整年：只出"x年"
        assertEquals("3年", HrDates.tenureText("20231013", "20261013"));
        //未到整年：2年11个月（第三个满月点 2026-10-20 未到）
        assertEquals("2年11个月", HrDates.tenureText("20231020", "20261013"));
    }

    @Test
    void underOneYearShownAsMonthsOnly() {
        assertEquals("8个月", HrDates.tenureText("20260205", "20261013"));
    }

    @Test
    void yearsAndMonthsCombined() {
        assertEquals("2年2个月", HrDates.tenureText("20240813", "20261013"));
        //跨年借位：11-05 入职到次年 02-03 = 2 个月（第三个满月点 02-05 未到）
        assertEquals("2个月", HrDates.tenureText("20261105", "20270203"));
    }

    @Test
    void illegalInputFailsFast() {
        assertThrows(IllegalArgumentException.class, () -> HrDates.tenureText(null, "20261013"));
        assertThrows(IllegalArgumentException.class, () -> HrDates.tenureText("NONE", "20261013"));
        assertThrows(IllegalArgumentException.class, () -> HrDates.tenureText("20261013", " "));
        assertThrows(IllegalArgumentException.class, () -> HrDates.tenureText("20261014", "20261013"));
        //格式非法（非 yyyyMMdd）也统一转 IllegalArgumentException（与 javadoc 声明一致）
        assertThrows(IllegalArgumentException.class, () -> HrDates.tenureText("2026-10-13", "20261013"));
    }
}
