package org.farm2.perf.utils;

/**
 * 公示/申诉双期限截止时刻推算（P5-R2a，详设 §6.3）。
 *
 * <p>纯函数、无 now()：开始时刻由入参注入，便于单测固定日历锚点。
 * 日期部分复用 {@link PerfWorkdayTool}（只跳周六日、不认法定节假日），
 * 时刻部分统一补 23:59:59——0 个工作日=开始当天截止，正数从次日起数 N 个工作日。
 *
 * @author farm2-perf
 */
public final class PerfPublicityDeadlineTool {

    /** 截止时刻固定为当日 23:59:59 */
    private static final String END_OF_DAY = "235959";

    private PerfPublicityDeadlineTool() {
    }

    /**
     * 开始时刻叠加 N 个工作日的当日截止时刻。
     *
     * @param begin14  开始时刻 yyyyMMddHHmmss（通常=开始公示的当前时刻）
     * @param workdays 工作日数：0=开始当天 23:59:59；正数向后跳周末数 N 个工作日
     * @return 截止时刻 yyyyMMddHHmmss
     */
    public static String endOfDayAfterWorkdays(String begin14, int workdays) {
        if (begin14 == null || begin14.length() < 8) {
            throw new IllegalArgumentException("开始时刻须为 yyyyMMddHHmmss 14 位:" + begin14);
        }
        String endDate8 = PerfWorkdayTool.plusWorkdays(begin14.substring(0, 8), workdays);
        return endDate8 + END_OF_DAY;
    }
}
