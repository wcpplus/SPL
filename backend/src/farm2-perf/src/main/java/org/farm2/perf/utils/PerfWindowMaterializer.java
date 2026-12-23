package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 评价窗口物化（P4-F1-4，详设 §2.2/§5.4）：评价组 WINDJSON（{"start":"D-5","end":"D+10"}）
 * 以周期截止日 ENDDATE 为 D（两个偏移都对结束日），物化为 14 位时刻：
 * 窗起=偏移日当天 000000、窗止=偏移日当天 235959。纯函数。
 *
 * <p>偏移界 {@link #MAX_OFFSET_DAYS}（±3650 天≈10 年）：防手滑配出公元 2739 年窗口
 * 或超长串撑爆 varchar(14)；保存链（checkWindjson/validator E7）与物化器共用
 * {@link #parseOffset} 同一把尺。
 *
 * @author farm2-perf
 */
public final class PerfWindowMaterializer {

    private PerfWindowMaterializer() {
    }

    /** 偏移上下限（天）：D±3650 */
    public static final int MAX_OFFSET_DAYS = 3650;

    /** 物化结果：winBegin/winEnd 均为 yyyyMMddHHmmss */
    public record MaterializedWindow(String winBegin, String winEnd) {
    }

    /** STRICT：20260230 不静默回退 2/28，直接判非法（SMART 解析曾让 catch 成死代码） */
    private static final DateTimeFormatter D8 =
            DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern OFFSET = Pattern.compile("^D([+-]\\d{1,4})$");

    /**
     * @param endDate  周期截止日 yyyyMMdd（=D）
     * @param windJson 窗口配置 {start,end}，空串返回 null（无窗组不建行）
     */
    public static MaterializedWindow materialize(String endDate, String windJson) {
        if (StringUtils.isBlank(windJson)) {
            return null;
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(windJson);
        } catch (Exception e) {
            throw new IllegalArgumentException("评价窗口不是合法 JSON:" + windJson);
        }
        int startOffset = parseOffset(obj == null ? null : obj.getString("start"));
        int endOffset = parseOffset(obj == null ? null : obj.getString("end"));
        if (startOffset > endOffset) {
            throw new IllegalArgumentException(
                    "评价窗口起偏移不能晚于止偏移（D" + signed(startOffset) + " > D" + signed(endOffset) + "）");
        }
        LocalDate base;
        try {
            base = LocalDate.parse(endDate, D8);
        } catch (Exception e) {
            throw new IllegalArgumentException("周期截止日不是合法 yyyyMMdd:" + endDate);
        }
        try {
            String winBegin = base.plusDays(startOffset).format(DateTimeFormatter.BASIC_ISO_DATE) + "000000";
            String winEnd = base.plusDays(endOffset).format(DateTimeFormatter.BASIC_ISO_DATE) + "235959";
            return new MaterializedWindow(winBegin, winEnd);
        } catch (Exception e) {
            //界内偏移理论不可达；留防御给未来调界时的日期溢出
            throw new IllegalArgumentException("评价窗口偏移后的日期越界:" + windJson);
        }
    }

    /**
     * 解析并校验单个 D±N 偏移（保存链与物化器共用）：
     * 形状 D±1~4 位数字、绝对值≤{@link #MAX_OFFSET_DAYS}。
     */
    public static int parseOffset(String raw) {
        if (StringUtils.isBlank(raw)) {
            throw new IllegalArgumentException("评价窗口缺少偏移（须为 D±N，如 D-5）");
        }
        Matcher m = OFFSET.matcher(raw.trim());
        if (!m.matches()) {
            throw new IllegalArgumentException("评价窗口偏移须为 D±N 格式（如 D-5 / D+10，绝对值≤"
                    + MAX_OFFSET_DAYS + " 天）:" + raw);
        }
        int n;
        try {
            n = Integer.parseInt(m.group(1));
        } catch (NumberFormatException e) {
            //正则限位数后理论不可达，保留友好异常
            throw new IllegalArgumentException("评价窗口偏移数字非法:" + raw);
        }
        if (Math.abs(n) > MAX_OFFSET_DAYS) {
            throw new IllegalArgumentException("评价窗口偏移不能超过 ±" + MAX_OFFSET_DAYS + " 天:" + raw);
        }
        return n;
    }

    private static String signed(int n) {
        return n >= 0 ? "+" + n : String.valueOf(n);
    }
}
