package org.farm2.perf.utils;

import org.apache.commons.lang3.StringUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * 工作日推算（F1b 目标确认截止日，D-72）。
 *
 * <p>口径：只跳周六、周日，不认法定节假日（系统无节假日数据源，UI 须注明"按周末推算"）。
 * 与 {@link PerfCyclePeriodTool} 同为纯函数、无 now()，参照日由入参注入便于测试。
 * 周末判定用 JDK {@link DayOfWeek} 枚举（同包 PerfCyclePeriodTool 已用的 java.time 基元），
 * 不直接操作 Calendar。
 *
 * <p>语义（与 CONFIRMDAYS 注释对齐）：0=基准日当天；正数=向后推 N 个工作日；
 * 负数=向前推 |N| 个工作日（负期限=周期开始前完成确认）。基准日本身是否周末只在 0 步时原样保留，
 * 非 0 步的每一跳都落在工作日。
 *
 * @author farm2-perf
 */
public final class PerfWorkdayTool {

    private PerfWorkdayTool() {
    }

    private static final DateTimeFormatter D8 = DateTimeFormatter.ofPattern("yyyyMMdd");

    /**
     * 基准日叠加 N 个工作日。
     *
     * @param baseDate8 基准日 yyyyMMdd（通常=周期起始日；不定期=实例起始日）
     * @param workdays  工作日偏移：0 原样返回、正向后、负向前
     * @return 结果日 yyyyMMdd
     */
    public static String plusWorkdays(String baseDate8, int workdays) {
        if (StringUtils.isBlank(baseDate8)) {
            throw new IllegalArgumentException("基准日不能为空");
        }
        final LocalDate base;
        try {
            base = LocalDate.parse(baseDate8, D8);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("基准日须为 yyyyMMdd 8 位日期:" + baseDate8, e);
        }
        if (workdays == 0) {
            return baseDate8;
        }
        LocalDate cursor = base;
        if (workdays > 0) {
            for (int i = 0; i < workdays; i++) {
                cursor = cursor.plusDays(1);
                //不可用 with(DayOfWeek.MONDAY)：那是同一 ISO 周内向回对齐，周末会跳回本周一
                if (cursor.getDayOfWeek() == DayOfWeek.SATURDAY) {
                    cursor = cursor.plusDays(2);
                } else if (cursor.getDayOfWeek() == DayOfWeek.SUNDAY) {
                    cursor = cursor.plusDays(1);
                }
            }
        } else {
            for (int i = 0; i < -workdays; i++) {
                cursor = cursor.minusDays(1);
                if (cursor.getDayOfWeek() == DayOfWeek.SUNDAY) {
                    cursor = cursor.minusDays(2);
                } else if (cursor.getDayOfWeek() == DayOfWeek.SATURDAY) {
                    cursor = cursor.minusDays(1);
                }
            }
        }
        return cursor.format(D8);
    }
}
