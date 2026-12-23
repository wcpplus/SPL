package org.farm2.hr.timer;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * 生日提醒的日期窗口计算（纯函数，供扫描器与单测共用）。
 *
 * <p>口径：生日按 MMdd 匹配；今年生日已过则算明年（跨年档归属明年 YEAR）；
 * 2 月 29 日生日在平年按 2 月 28 日计（合法日期兜底，实务通行口径）。
 * 非法/不完整生日串（非 8 位、非真实日历日）返回 null 跳过。
 *
 * @author farm2-hr
 */
public final class HrEmpBirthdayCalendar {

    private static final DateTimeFormatter FMT = DateTimeFormatter.BASIC_ISO_DATE;

    private HrEmpBirthdayCalendar() {
    }

    /**
     * 下一个生日相对 today 的剩余天数（今天生日=0；今天之前已过的今年生日算明年）。
     *
     * @param birthday yyyyMMdd（须已 trim）
     * @param today    基准日
     * @return 剩余天数；生日串非法返回 null
     */
    public static Long daysToNextBirthday(String birthday, LocalDate today) {
        LocalDate birth = parse(birthday);
        if (birth == null) {
            return null;
        }
        return ChronoUnit.DAYS.between(today, nextBirthday(birth, today));
    }

    /**
     * 下一个生日的年份（跨年场景：今年生日已过则下一年），非法生日串返回 null。
     * 用于提醒队列 uk(USERKEY, YEAR, TIER) 的 YEAR 列。
     */
    public static Integer nextBirthdayYear(String birthday, LocalDate today) {
        LocalDate birth = parse(birthday);
        if (birth == null) {
            return null;
        }
        return nextBirthday(birth, today).getYear();
    }

    /** 当年/下一年生日日期（yyyyMMdd），非法返回 null */
    public static String nextBirthdayDate(String birthday, LocalDate today) {
        LocalDate birth = parse(birthday);
        if (birth == null) {
            return null;
        }
        return nextBirthday(birth, today).format(FMT);
    }

    /** 今年生日（MMdd 保持，今年生日已过则明年；0229 平年按 0228） */
    private static LocalDate nextBirthday(LocalDate birth, LocalDate today) {
        LocalDate thisYear = sameDayInYear(birth, today.getYear());
        return thisYear.isBefore(today) ? sameDayInYear(birth, today.getYear() + 1) : thisYear;
    }

    /** MMdd 在指定年份的日期（0229 平年收为 0228） */
    private static LocalDate sameDayInYear(LocalDate birth, int year) {
        int month = birth.getMonthValue();
        int day = birth.getDayOfMonth();
        if (month == 2 && day == 29 && !java.time.Year.isLeap(year)) {
            day = 28;
        }
        return LocalDate.of(year, month, day);
    }

    /** 8 位真实日历日解析（yyyyMMdd），非法返回 null */
    private static LocalDate parse(String birthday) {
        if (birthday == null || !birthday.matches("^\\d{8}$")) {
            return null;
        }
        try {
            return LocalDate.parse(birthday, FMT);
        } catch (Exception e) {
            return null;
        }
    }
}
