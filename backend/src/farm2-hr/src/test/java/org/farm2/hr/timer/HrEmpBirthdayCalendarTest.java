package org.farm2.hr.timer;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 生日日期窗口计算：今年未过/已过（跨年记明年）、当天=0、0229 平年收 0228、非法串 null。
 */
class HrEmpBirthdayCalendarTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 15);

    @Test
    void birthdayLaterThisYear() {
        //生日 10-20，today 10-15：剩 5 天，档归今年
        assertEquals(5L, HrEmpBirthdayCalendar.daysToNextBirthday("19901020", TODAY));
        assertEquals(2026, HrEmpBirthdayCalendar.nextBirthdayYear("19901020", TODAY));
        assertEquals("20261020", HrEmpBirthdayCalendar.nextBirthdayDate("19901020", TODAY));
    }

    @Test
    void birthdayTodayIsZero() {
        assertEquals(0L, HrEmpBirthdayCalendar.daysToNextBirthday("19851015", TODAY));
    }

    @Test
    void passedBirthdayGoesToNextYear() {
        //生日 10-10 已过：下一个生日在明年 10-10（360 天），档归明年
        assertEquals(360L, HrEmpBirthdayCalendar.daysToNextBirthday("19901010", TODAY));
        assertEquals(2027, HrEmpBirthdayCalendar.nextBirthdayYear("19901010", TODAY));
        assertEquals("20271010", HrEmpBirthdayCalendar.nextBirthdayDate("19901010", TODAY));
    }

    @Test
    void leapDayFallsBackToFeb28InCommonYear() {
        //2027 为平年：0229 生日按 0228 计
        LocalDate feb2027 = LocalDate.of(2027, 2, 1);
        assertEquals("20270228", HrEmpBirthdayCalendar.nextBirthdayDate("20000229", feb2027));
        //2028 闰年：按 0229 计
        LocalDate feb2028 = LocalDate.of(2028, 2, 1);
        assertEquals("20280229", HrEmpBirthdayCalendar.nextBirthdayDate("20000229", feb2028));
    }

    @Test
    void invalidBirthdayReturnsNull() {
        assertNull(HrEmpBirthdayCalendar.daysToNextBirthday("1990102", TODAY));//非 8 位
        assertNull(HrEmpBirthdayCalendar.daysToNextBirthday("19901301", TODAY));//13 月
        assertNull(HrEmpBirthdayCalendar.daysToNextBirthday("19901040", TODAY));//40 日
        assertNull(HrEmpBirthdayCalendar.daysToNextBirthday(null, TODAY));
        assertNull(HrEmpBirthdayCalendar.nextBirthdayYear("19900230", TODAY));//2 月 30 日
    }
}
