package org.farm2.perf.constant;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 数据池级聚合词汇（F6-4 ExtractionResolver 专用，独立于引擎票间聚合 UNITAGGR）。
 *
 * <p>同名术语两套语义，施工严禁串用：
 * <ul>
 *   <li>池级 <b>trimmean</b> 的 n 是百分比（去头尾各 n% 行，0~50 整数），
 *       截完不足 3 行运行期降级 avg；票间 UNITAGGR 的 trimmean 是"去 N 个样本"（仅 1/2）；</li>
 *   <li>池级 <b>count_ratio</b> 输出 0~1 比率、不乘满分（乘满分是后续指标公式的事）；
 *       票间 UNITAGGR 的 count_ratio 是得分率计票。</li>
 * </ul>
 *
 * <p>存储形态：裸词 sum/avg/max/min/first/last/count/median；
 * 带参 JSON：{@code {"fn":"trimmean","n":20}}、{@code {"fn":"count_ratio","rate":0.8}}。
 *
 * @author farm2-perf
 */
public enum PerfAggrEnum {

    /** 累加 */
    SUM("sum"),
    /** 平均 */
    AVG("avg"),
    /** 最大 */
    MAX("max"),
    /** 最小 */
    MIN("min"),
    /** 最早一条（OCCURDATE,RECEIVETIME,ID 确定性排序） */
    FIRST("first"),
    /** 最新一条（同序；选项型"直取"复用本词，A10 多条取最新） */
    LAST("last"),
    /** 行数计数 */
    COUNT("count"),
    /** 中位数 */
    MEDIAN("median"),
    /** 截尾均值（带参：去头尾各 n% 行） */
    TRIMMEAN("trimmean"),
    /** 达标率（带参：达标行数÷总行数，输出 0~1） */
    COUNT_RATIO("count_ratio");

    /** 裸词集合（不带参的 8 个） */
    private static final Set<PerfAggrEnum> BARE = Set.of(SUM, AVG, MAX, MIN, FIRST, LAST, COUNT, MEDIAN);
    /** 选项型值仅允许的两个聚合 */
    private static final Set<PerfAggrEnum> OPTION_ALLOWED = Set.of(LAST, COUNT_RATIO);
    /** 达标率阈值小数位上限（与票间口径一致，≤2 位，如 0.8=80%） */
    private static final int RATE_SCALE = 2;
    /** 截尾百分比上下限（0=不截，50=去头尾各半） */
    private static final int TRIM_PCT_MIN = 0;
    private static final int TRIM_PCT_MAX = 50;

    private final String code;

    PerfAggrEnum(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public static PerfAggrEnum ofCode(String code) {
        return Arrays.stream(values())
                .filter(e -> e.code.equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("非法的池级聚合方式:" + code));
    }

    /** 选项型（11）值只许"最新一条/达标率"，其余八个聚合仅数字型可用 */
    public static boolean allowedForOption(PerfAggrEnum aggr) {
        return OPTION_ALLOWED.contains(aggr);
    }

    /**
     * 校验+归一为规范存储串。裸词原样返回；带参形态重序列化保证键序与数值形状稳定
     * （保存-回读一致性的硬约束，EVALREF 归一化与本方法同口径）。
     */
    public static String normalize(String raw) {
        Spec spec = parse(raw);
        return spec.toCanonical();
    }

    /**
     * 解析聚合配置为带参规格。裸词必须命中 8 个裸词之一；trimmean/count_ratio 必须走 JSON 带参。
     */
    public static Spec parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("聚合方式不能为空");
        }
        String s = raw.trim();
        if (!s.startsWith("{")) {
            PerfAggrEnum fn = ofCode(s);
            if (!BARE.contains(fn)) {
                throw new IllegalArgumentException(fn == TRIMMEAN || fn == COUNT_RATIO
                        ? "聚合方式 " + fn.code + " 必须带参数 JSON 配置"
                        : "非法的池级聚合方式:" + s);
            }
            return new Spec(fn, null, null);
        }
        JSONObject o;
        try {
            o = JSON.parseObject(s);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("聚合方式不是合法 JSON:" + s);
        }
        if (o == null) {
            throw new IllegalArgumentException("聚合方式配置不是合法 JSON 对象:" + s);
        }
        PerfAggrEnum fn = ofCode(o.getString("fn"));
        if (fn == TRIMMEAN) {
            //getInteger 会把 2.5 强转 2 静默吞小数，必须先按 BigDecimal 校整数性
            BigDecimal nDecimal = o.getBigDecimal("n");
            if (nDecimal == null || nDecimal.stripTrailingZeros().scale() > 0) {
                throw new IllegalArgumentException(
                        "截尾均值的截尾百分比 n 必须是 " + TRIM_PCT_MIN + "~" + TRIM_PCT_MAX + " 的整数");
            }
            int n = nDecimal.intValueExact();
            if (n < TRIM_PCT_MIN || n > TRIM_PCT_MAX) {
                throw new IllegalArgumentException(
                        "截尾均值的截尾百分比 n 必须是 " + TRIM_PCT_MIN + "~" + TRIM_PCT_MAX + " 的整数");
            }
            return new Spec(fn, n, null);
        }
        if (fn == COUNT_RATIO) {
            BigDecimal rate = o.getBigDecimal("rate");
            if (rate == null || rate.compareTo(BigDecimal.ZERO) <= 0
                    || rate.compareTo(BigDecimal.ONE) > 0) {
                throw new IllegalArgumentException("达标率阈值 rate 须为 0~1 之间的小数（如 0.8=80%）");
            }
            if (rate.stripTrailingZeros().scale() > RATE_SCALE) {
                throw new IllegalArgumentException("达标率阈值小数位不能超过 " + RATE_SCALE + " 位");
            }
            return new Spec(fn, null, rate);
        }
        throw new IllegalArgumentException("聚合方式 " + fn.code + " 不支持参数形态，请改用裸词");
    }

    /**
     * 解析后的聚合规格：trimmean 取 trimPct、count_ratio 取 rate，其余两参为 null。
     */
    public record Spec(PerfAggrEnum fn, Integer trimPct, BigDecimal rate) {

        public boolean isTrimmean() {
            return fn == TRIMMEAN;
        }

        public boolean isCountRatio() {
            return fn == COUNT_RATIO;
        }

        /** 规范化存储串（裸词/带参 JSON），与 {@link PerfAggrEnum#normalize} 输出一致 */
        public String toCanonical() {
            if (isTrimmean()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("fn", TRIMMEAN.code);
                m.put("n", trimPct);
                return JSON.toJSONString(m);
            }
            if (isCountRatio()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("fn", COUNT_RATIO.code);
                m.put("rate", rate);
                return JSON.toJSONString(m);
            }
            return fn.code;
        }
    }
}
