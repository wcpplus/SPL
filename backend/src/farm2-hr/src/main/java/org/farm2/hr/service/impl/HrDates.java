package org.farm2.hr.service.impl;

import org.farm2.tools.i18n.I18n;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * HR 日期工具（yyyyMMdd 字符串；'NONE' 表示无限期）
 *
 * @author farm2-hr
 */
final class HrDates {

    private HrDates() {
    }

    /**
     * 司龄/工龄文案（v0.18.0 门户头卡）：整年只出"x年"，不足一年只出"x个月"，不足一月="不足1个月"。
     * 月末补偿：endDay < startDay 时该月不计整月（01-31 入职到 02-28 仍为不足 1 个月）。
     * 入参非法（空/NONE/不可解析/截止早于起始）统一抛 IllegalArgumentException。
     */
    static String tenureText(String startYmd, String endYmd) {
        if (isNone(startYmd) || isNone(endYmd)) {
            throw new IllegalArgumentException(I18n.msg("司龄起止日期不能为空"));
        }
        LocalDate start;
        LocalDate end;
        try {
            start = LocalDate.parse(startYmd, DateTimeFormatter.BASIC_ISO_DATE);
            end = LocalDate.parse(endYmd, DateTimeFormatter.BASIC_ISO_DATE);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(I18n.msg("司龄日期格式必须为yyyyMMdd"), e);
        }
        if (end.isBefore(start)) {
            throw new IllegalArgumentException(I18n.msg("司龄截止日期不能早于起始日期"));
        }
        int years = end.getYear() - start.getYear();
        int months = end.getMonthValue() - start.getMonthValue();
        if (end.getDayOfMonth() < start.getDayOfMonth()) {
            months--;
        }
        if (months < 0) {
            years--;
            months += 12;
        }
        if (years == 0 && months == 0) {
            return I18n.msg("不足1个月");
        }
        if (years == 0) {
            return I18n.msg("?个月", months);
        }
        return months == 0 ? I18n.msg("?年", years) : I18n.msg("?年?个月", years, months);
    }

    /** 前一天（LocalDate 计算，跨月/跨年安全；禁字符串减 1） */
    static String dayBefore(String yyyymmdd) {
        return LocalDate.parse(yyyymmdd, DateTimeFormatter.BASIC_ISO_DATE)
                .minusDays(1)
                .format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    /** 后一天（LocalDate 计算，跨月/跨年安全） */
    static String dayAfter(String yyyymmdd) {
        return LocalDate.parse(yyyymmdd, DateTimeFormatter.BASIC_ISO_DATE)
                .plusDays(1)
                .format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    static boolean isNone(String date) {
        return date == null || date.equals("NONE") || date.isBlank();
    }

    /** 区间比较用：NONE 视为无限大 */
    static String endOrMax(String enddate) {
        return isNone(enddate) ? "99999999" : enddate;
    }
}
