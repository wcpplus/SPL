package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfAggrEnum;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfDataValue;
import org.farm2.perf.dto.PerfOptionItem;
import org.farm2.perf.utils.PerfExtractRules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * F6-4 数据池原始值折叠器（纯函数，无 Spring/DAO 依赖）。
 *
 * <p>纪律：①折叠严格在原始值层，先折叠后才进指标公式，禁止先各算分再平均；
 * ②确定性排序 OCCURDATE,RECEIVETIME,ID；③count_ratio 输出 0~1 比率不乘满分；
 * ④与票间 UNITAGGR 同名术语语义不同（trimmean 按百分比截尾、少行降级 avg），
 * 见 {@link PerfAggrEnum} 类注释。
 *
 * @author farm2-perf
 */
public final class PerfPoolAggregator {

    /** 均值/中位数/截尾/比率的统一运算精度（输入 SCALE 之外的中间精度） */
    private static final int CALC_SCALE = 6;
    /** 截尾后剩余行数下限（少于 3 行降级全量平均） */
    private static final int TRIM_MIN_REMAIN = 3;

    private PerfPoolAggregator() {
    }

    /**
     * 折叠结果。
     *
     * @param value    数字聚合=BigDecimal；选项 last=选项值字符串
     * @param srcIds   参与折叠的池行 ID（确定性时序，去重由调用方按注册行边界保证）
     * @param degraded 降级标记（trimmean 少行降级 avg）
     * @param note     降级/旁注（写入 SRCIDS 侧旁注，无则 null）
     */
    public record Fold(Object value, List<String> srcIds, boolean degraded, String note) {
    }

    /** 确定性时序：业务日→接收时间→行 ID（null 兜底防脏数据 NPE） */
    private static final Comparator<PerfDataValue> TIME_ORDER =
            Comparator.comparing(PerfDataValue::getOccurdate, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(PerfDataValue::getReceivetime, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(PerfDataValue::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    public static Fold fold(List<PerfDataValue> rows, PerfDataRegister register, PerfAggrEnum.Spec spec) {
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("取数折叠输入为空（零行应走空值三策，不进折叠器）");
        }
        List<PerfDataValue> ordered = rows.stream().sorted(TIME_ORDER).toList();
        List<String> ids = ordered.stream().map(PerfDataValue::getId).toList();
        PerfAggrEnum fn = spec.fn();
        return switch (fn) {
            case SUM -> new Fold(sumNum(ordered), ids, false, null);
            case AVG -> new Fold(avgNum(ordered), ids, false, null);
            case MAX -> new Fold(numStream(ordered).max(BigDecimal::compareTo).orElseThrow(), ids, false, null);
            case MIN -> new Fold(numStream(ordered).min(BigDecimal::compareTo).orElseThrow(), ids, false, null);
            case COUNT -> new Fold(BigDecimal.valueOf(ordered.size()), ids, false, null);
            case FIRST -> single(ordered.get(0), register, ids);
            case LAST -> single(ordered.get(ordered.size() - 1), register, ids);
            case MEDIAN -> new Fold(median(ordered), ids, false, null);
            case TRIMMEAN -> trimmean(ordered, ids, spec.trimPct());
            case COUNT_RATIO -> new Fold(countRatio(ordered, register, spec.rate()), ids, false, null);
        };
    }

    /*--------------------------------- 单值（first/last，数字/选项分流） ---------------------------------*/

    private static Fold single(PerfDataValue row, PerfDataRegister register, List<String> ids) {
        Object value = org.farm2.perf.utils.PerfValueType.isOption(register.getValuetype())
                ? row.getOptval() : row.getNumval();
        return new Fold(value, ids, false, null);
    }

    /*--------------------------------- 数字统计 ---------------------------------*/

    private static BigDecimal sumNum(List<PerfDataValue> rows) {
        return numStream(rows).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal avgNum(List<PerfDataValue> rows) {
        return sumNum(rows).divide(BigDecimal.valueOf(rows.size()), CALC_SCALE, RoundingMode.HALF_UP);
    }

    private static java.util.stream.Stream<BigDecimal> numStream(List<PerfDataValue> rows) {
        return rows.stream().map(PerfDataValue::getNumval);
    }

    /** 中位数：奇取中、偶取中间两位均值（CALC_SCALE 半入） */
    private static BigDecimal median(List<PerfDataValue> rows) {
        List<BigDecimal> vals = numStream(rows).sorted().toList();
        int n = vals.size();
        if (n % 2 == 1) {
            return vals.get(n / 2);
        }
        return vals.get(n / 2 - 1).add(vals.get(n / 2))
                .divide(BigDecimal.valueOf(2), CALC_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * 截尾均值：k=floor(行数×n%/100)，值升序后上下各截 k 行求均值；
     * 剩余行数 &lt;3 降级全量 avg 并打旁注（票间 trimmean 的"去 N 个样本"语义不适用本器）。
     */
    private static Fold trimmean(List<PerfDataValue> timeOrdered, List<String> ids, int pct) {
        List<BigDecimal> vals = numStream(timeOrdered).sorted().toList();
        int n = vals.size();
        int k = Math.floorDiv(n * pct, 100);
        int remain = n - 2 * k;
        if (remain < TRIM_MIN_REMAIN) {
            return new Fold(avgNum(timeOrdered), ids, true,
                    "截尾百分比 " + pct + "% 截后仅剩 " + remain + " 行（<3），降级全量平均");
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = k; i < n - k; i++) {
            sum = sum.add(vals.get(i));
        }
        return new Fold(sum.divide(BigDecimal.valueOf(remain), CALC_SCALE, RoundingMode.HALF_UP),
                ids, false, null);
    }

    /*--------------------------------- 达标率 ---------------------------------*/

    /**
     * 达标行数÷总行数，输出 0~1 比率（CALC_SCALE）。
     * 数字行：numval ≥ MAXVAL×rate；选项行：映射档分 ≥ 满分（最大档分）×rate。
     */
    private static BigDecimal countRatio(List<PerfDataValue> rows, PerfDataRegister register, BigDecimal rate) {
        int pass = 0;
        if (org.farm2.perf.utils.PerfValueType.isOption(register.getValuetype())) {
            List<PerfOptionItem> options = PerfExtractRules.parseOptionsSafe(register.getOptionsjson());
            BigDecimal fullScore = options.stream().map(PerfOptionItem::getScore)
                    .filter(java.util.Objects::nonNull).max(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
            BigDecimal threshold = fullScore.multiply(rate);
            java.util.Map<String, BigDecimal> scoreByOpt = new java.util.HashMap<>();
            for (PerfOptionItem o : options) {
                scoreByOpt.put(o.getValue(), o.getScore());
            }
            for (PerfDataValue row : rows) {
                BigDecimal score = scoreByOpt.get(row.getOptval());
                if (score != null && score.compareTo(threshold) >= 0) {
                    pass++;
                }
            }
        } else {
            //运行期纵深防御：保存期已拦 MAXVAL 为空，注册行快照漂移（停用/编辑）时给中文语义异常而非裸 NPE
            if (register.getMaxval() == null) {
                throw new IllegalArgumentException(
                        "数字型值配达标率必须有数值上限作为判据，但注册行「" + register.getRegname()
                                + "」MAXVAL 快照为空");
            }
            BigDecimal threshold = register.getMaxval().multiply(rate);
            for (PerfDataValue row : rows) {
                if (row.getNumval() != null && row.getNumval().compareTo(threshold) >= 0) {
                    pass++;
                }
            }
        }
        return BigDecimal.valueOf(pass).divide(BigDecimal.valueOf(rows.size()), CALC_SCALE, RoundingMode.HALF_UP);
    }
}
