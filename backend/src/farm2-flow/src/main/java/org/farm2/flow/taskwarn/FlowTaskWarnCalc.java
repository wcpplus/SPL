package org.farm2.flow.taskwarn;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * 任务预警纯计算（v0.18.0 SLA）：时刻换算、级别判定、剩余文案。
 * 排队（FlowTaskWarnServiceImpl）与待办行装饰（FlowTaskServiceImpl）共用，保证两端口径一致。
 *
 * @author SPL
 */
public final class FlowTaskWarnCalc {

    public static final String LEVEL_NORMAL = "NORMAL";
    public static final String LEVEL_WARN = "WARN";
    public static final String LEVEL_DUE = "DUE";

    private static final DateTimeFormatter TIME14 = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private FlowTaskWarnCalc() {
    }

    /** time14 加秒（小数小时换算；跨日/跨月/跨年由 LocalDateTime 保证） */
    public static String plusSeconds(String time14, long seconds) {
        return LocalDateTime.parse(time14, TIME14).plusSeconds(seconds).format(TIME14);
    }

    /** 小时（可为小数）转秒 */
    public static long hoursToSeconds(double hours) {
        return (long) (hours * 3600);
    }

    /**
     * 待办行装饰：按任务 CTIME + 节点时长实时算级别与剩余文案（不冗余落库）。
     * 双配：过 due 点=DUE、过 warn 点=WARN；仅配 warn：只到 WARN（无硬期限）；
     * 未配置返回空 Map（调用方不加字段）。
     *
     * @return 可选键 DEADLINE(time14)/WARNLEVEL/REMAINTEXT
     */
    public static Map<String, String> decorate(String ctime14, Double warnHours, Double dueHours,
                                               LocalDateTime now) {
        double warn = warnHours == null ? 0d : warnHours;
        double due = dueHours == null ? 0d : dueHours;
        if (warn <= 0 && due <= 0 || ctime14 == null || ctime14.length() != 14) {
            return Map.of();
        }
        LocalDateTime start = LocalDateTime.parse(ctime14, TIME14);
        LocalDateTime warnAt = warn > 0 ? start.plusSeconds(hoursToSeconds(warn)) : null;
        if (due > 0) {
            LocalDateTime deadline = start.plusSeconds(hoursToSeconds(due));
            String level = !now.isBefore(deadline) ? LEVEL_DUE
                    : (warnAt != null && !now.isBefore(warnAt) ? LEVEL_WARN : LEVEL_NORMAL);
            return Map.of(
                    "DEADLINE", deadline.format(TIME14),
                    "WARNLEVEL", level,
                    "REMAINTEXT", remainText(now, deadline));
        }
        String level = warnAt != null && !now.isBefore(warnAt) ? LEVEL_WARN : LEVEL_NORMAL;
        return Map.of("WARNLEVEL", level);
    }

    /** 剩余/超期文案：不足 1 小时显分钟；满 24 小时显"天[+小时]"；已过点前缀"已超期" */
    public static String remainText(LocalDateTime now, LocalDateTime deadline) {
        long seconds = Duration.between(now, deadline).getSeconds();
        String prefix = seconds < 0 ? "已超期" : "剩";
        seconds = Math.abs(seconds);
        if (seconds < 3600) {
            long minutes = Math.max(1, seconds / 60);
            return prefix + minutes + "分钟";
        }
        long hours = seconds / 3600;
        if (hours >= 24) {
            return prefix + (hours / 24) + "天"
                    + (hours % 24 == 0 ? "" : (hours % 24) + "小时");
        }
        return prefix + hours + "小时";
    }
}
