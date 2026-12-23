package org.farm2.perf.utils;

import org.apache.commons.lang3.StringUtils;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.WeekFields;

/**
 * 自然周期默认期间与默认名（P4-F1-4，拍板口径见 P4-详设 §5.4）。
 *
 * <p>核心规则（承 P2-19）：锚点日=每周期<b>起始</b>日；实例按<b>窗口结束日</b>所在自然周期命名
 * （年锚 07-01 时 2025-07-01~2026-06-30 那期结束日在 2026，名"2026年度考核"）。
 * 锚点日超过当月天数回退当月最后一天。纯函数无 now()，today 由调用方注入便于测试。
 *
 * <ul>
 *   <li>0 周：anchor 1~7（周一~周日，空=1）；结束日=起始+6 天；名=ISO 周年/周序。</li>
 *   <li>1 月：anchor 1~31（空=1）；名=结束日年月。</li>
 *   <li>2 季/3 半年/4 年：anchor=MM-dd（空=01-01），步长 3/6/12 月；
 *       季名按结束日自然季度，半年名按结束日月份上下半。</li>
 *   <li>5 不定期：无默认期间，{@link #resolve} 返回 null，名称手输（建议值见 irregularSuggestName）。</li>
 * </ul>
 *
 * @author farm2-perf
 */
public final class PerfCyclePeriodTool {

    private PerfCyclePeriodTool() {
    }

    /** 周期解析结果：起止 yyyyMMdd + 默认周期名 */
    public record Period(String beginDate, String endDate, String defaultName) {
    }

    private static final DateTimeFormatter D8 = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("MM-dd");
    private static final WeekFields ISO_WEEK = WeekFields.ISO;
    private static final String[] CN_QUARTER = {"一", "二", "三", "四"};

    /**
     * 解析 today 落入的那一期。
     *
     * @param cycletype 0周/1月/2季/3半年/4年/5不定期
     * @param anchor    项目配置锚点（可空=默认锚）
     * @param today     参照日（通常=服务器当天）
     * @return 期间+默认名；cycletype=5 返回 null
     */
    public static Period resolve(String cycletype, String anchor, LocalDate today) {
        if (today == null) {
            throw new IllegalArgumentException("参照日不能为空");
        }
        String type = StringUtils.trimToEmpty(cycletype);
        switch (type) {
            case "0":
                return week(anchor, today);
            case "1":
                return month(anchor, today);
            case "2":
                return stepMonth(anchor, today, 3, NameKind.QUARTER);
            case "3":
                return stepMonth(anchor, today, 6, NameKind.HALF_YEAR);
            case "4":
                return stepMonth(anchor, today, 12, NameKind.YEAR);
            case "5":
                return null;
            default:
                throw new IllegalArgumentException("周期节奏非法（0周/1月/2季/3半年/4年/5不定期）:" + cycletype);
        }
    }

    /** 不定期默认名建议：项目名+"考核-"+yyyyMMdd（仅预填，用户可改；调用方须按 NAME(128) 限长） */
    public static String irregularSuggestName(String projectName, LocalDate today) {
        if (today == null) {
            throw new IllegalArgumentException("参照日不能为空");
        }
        return StringUtils.defaultString(projectName) + "考核-" + today.format(D8);
    }

    /**
     * 重启后缀：终态同名周期数为 0 时返回原名；否则追加"-重启N"（N=终态同名数+1）。
     */
    public static String restartName(String baseName, int terminalSameNameCount) {
        if (terminalSameNameCount <= 0) {
            return baseName;
        }
        return baseName + "-重启" + (terminalSameNameCount + 1);
    }

    /*--------------------------------- 周 ---------------------------------*/

    private static Period week(String anchor, LocalDate today) {
        int a = parseAnchorWeekday(anchor);
        int dow = today.getDayOfWeek().getValue();//1周一~7周日
        int diff = (dow - a + 7) % 7;
        LocalDate begin = today.minusDays(diff);
        LocalDate end = begin.plusDays(6);
        int isoYear = end.get(ISO_WEEK.weekBasedYear());
        int isoWeek = end.get(ISO_WEEK.weekOfWeekBasedYear());
        return new Period(d8(begin), d8(end), isoYear + "年第" + isoWeek + "周考核");
    }

    private static int parseAnchorWeekday(String anchor) {
        String v = StringUtils.trimToNull(anchor);
        if (v == null) {
            return 1;//默认周一
        }
        if (!v.matches("^[1-7]$")) {
            throw new IllegalArgumentException("周度锚点须为 1~7（周一~周日）:" + anchor);
        }
        return Integer.parseInt(v);
    }

    /*--------------------------------- 月 ---------------------------------*/

    private static Period month(String anchor, LocalDate today) {
        int day = parseAnchorMonthDay(anchor, 1);
        YearMonth thisMonth = YearMonth.from(today);
        int anchorThisMonth = Math.min(day, thisMonth.lengthOfMonth());
        LocalDate begin;
        if (today.getDayOfMonth() >= anchorThisMonth) {
            begin = thisMonth.atDay(anchorThisMonth);
        } else {
            YearMonth prev = thisMonth.minusMonths(1);
            begin = prev.atDay(Math.min(day, prev.lengthOfMonth()));
        }
        YearMonth next = YearMonth.from(begin).plusMonths(1);
        LocalDate end = next.atDay(Math.min(day, next.lengthOfMonth())).minusDays(1);
        return new Period(d8(begin), d8(end), end.getYear() + "年" + end.getMonthValue() + "月考核");
    }

    private static int parseAnchorMonthDay(String anchor, int dflt) {
        String v = StringUtils.trimToNull(anchor);
        if (v == null) {
            return dflt;
        }
        if (!v.matches("^([1-9]|[12][0-9]|3[01])$")) {
            throw new IllegalArgumentException("月度锚点须为 1~31:" + anchor);
        }
        return Integer.parseInt(v);
    }

    /*--------------------------- 季/半年/年（月步长） ---------------------------*/

    private enum NameKind {QUARTER, HALF_YEAR, YEAR}

    /**
     * 月步长周期：锚点 MM-dd 为序列中的起始月日（短月回退月末），每 step 月一期。
     */
    private static Period stepMonth(String anchor, LocalDate today, int step, NameKind kind) {
        var md = parseAnchorMonthDayPair(anchor);
        int anchorMonth = md[0];
        int anchorDay = md[1];
        //以 2000 年为序列基准年做月份数轴
        int baseTotal = 2000 * 12 + (anchorMonth - 1);
        int todayTotal = today.getYear() * 12 + (today.getMonthValue() - 1);
        int k = Math.floorDiv(todayTotal - baseTotal, step);
        LocalDate begin = anchorAt(baseTotal + k * step, anchorDay);
        LocalDate nextBegin = anchorAt(baseTotal + (k + 1) * step, anchorDay);
        //短月回退可能让边界日错位，循环收敛（最多两次）
        while (today.isBefore(begin)) {
            k--;
            begin = anchorAt(baseTotal + k * step, anchorDay);
            nextBegin = anchorAt(baseTotal + (k + 1) * step, anchorDay);
        }
        while (!today.isBefore(nextBegin)) {
            k++;
            begin = anchorAt(baseTotal + k * step, anchorDay);
            nextBegin = anchorAt(baseTotal + (k + 1) * step, anchorDay);
        }
        LocalDate end = nextBegin.minusDays(1);
        return new Period(d8(begin), d8(end), stepName(end, kind));
    }

    /** 月份数轴上某点的锚点日（短月回退当月最后一天） */
    private static LocalDate anchorAt(int totalMonths, int anchorDay) {
        int year = Math.floorDiv(totalMonths, 12);
        int month = Math.floorMod(totalMonths, 12) + 1;
        YearMonth ym = YearMonth.of(year, month);
        return ym.atDay(Math.min(anchorDay, ym.lengthOfMonth()));
    }

    /** @return [月, 日]；空=01-01 */
    private static int[] parseAnchorMonthDayPair(String anchor) {
        String v = StringUtils.trimToNull(anchor);
        if (v == null) {
            return new int[]{1, 1};
        }
        try {
            java.time.MonthDay parsed = java.time.MonthDay.parse(v, MD);
            return new int[]{parsed.getMonthValue(), parsed.getDayOfMonth()};
        } catch (Exception e) {
            throw new IllegalArgumentException("周期锚点须为 MM-dd（如 07-01）:" + anchor);
        }
    }

    private static String stepName(LocalDate end, NameKind kind) {
        switch (kind) {
            case QUARTER:
                int q = (end.getMonthValue() - 1) / 3 + 1;
                return end.getYear() + "年第" + CN_QUARTER[q - 1] + "季度考核";
            case HALF_YEAR:
                return end.getYear() + "年" + (end.getMonthValue() <= 6 ? "上" : "下") + "半年考核";
            case YEAR:
            default:
                return end.getYear() + "年度考核";
        }
    }

    private static String d8(LocalDate d) {
        return d.format(D8);
    }

    /** 供提示/日志使用的中文节奏名 */
    public static String cycleTypeLabel(String cycletype) {
        if (cycletype == null) {
            return "未知";
        }
        return switch (cycletype) {
            case "0" -> "周";
            case "1" -> "月";
            case "2" -> "季";
            case "3" -> "半年";
            case "4" -> "年";
            case "5" -> "不定期";
            default -> "未知";
        };
    }
}
