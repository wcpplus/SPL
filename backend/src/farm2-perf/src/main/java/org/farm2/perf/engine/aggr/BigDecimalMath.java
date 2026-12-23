package org.farm2.perf.engine.aggr;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.List;

/**
 * 算分聚合数值内核（P3 §6/§8.2）：零 double、DECIMAL128 中间运算、
 * 唯一取整检查点在引擎边界（SCORE_SCALE=4 HALF_UP）。
 *
 * @author farm2-perf
 */
public final class BigDecimalMath {

    public static final MathContext MC = MathContext.DECIMAL128;
    public static final int SCORE_SCALE = 4;

    private BigDecimalMath() {
    }

    public static BigDecimal sum(List<BigDecimal> v) {
        return v.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 算术平均（DECIMAL128）；空集返回 null（调用方按缺失语义处理） */
    public static BigDecimal avg(List<BigDecimal> v) {
        if (v.isEmpty()) {
            return null;
        }
        return sum(v).divide(BigDecimal.valueOf(v.size()), MC);
    }

    public static BigDecimal max(List<BigDecimal> v) {
        return v.stream().max(BigDecimal::compareTo).orElse(null);
    }

    public static BigDecimal min(List<BigDecimal> v) {
        return v.stream().min(BigDecimal::compareTo).orElse(null);
    }

    /** 中位数（偶数个取中间两值平均）；输入会被复制排序，不改原列表 */
    public static BigDecimal median(List<BigDecimal> v) {
        if (v.isEmpty()) {
            return null;
        }
        List<BigDecimal> sorted = new java.util.ArrayList<>(v);
        sorted.sort(BigDecimal::compareTo);
        int n = sorted.size();
        if (n % 2 == 1) {
            return sorted.get(n / 2);
        }
        return sorted.get(n / 2 - 1).add(sorted.get(n / 2)).divide(BigDecimal.valueOf(2), MC);
    }

    /**
     * 去极值平均：去掉最高/最低各 n 个后平均。
     * 票数 ≤ 2n 时返回 null（调用方按 P2-15 承诺降级 avg，并记 warning）。
     */
    public static BigDecimal trimmedMean(List<BigDecimal> v, int n) {
        if (v.size() <= 2 * n) {
            return null;
        }
        List<BigDecimal> sorted = new java.util.ArrayList<>(v);
        sorted.sort(BigDecimal::compareTo);
        List<BigDecimal> kept = sorted.subList(n, sorted.size() - n);
        return sum(kept).divide(BigDecimal.valueOf(kept.size()), MC);
    }

    /**
     * count_ratio：优秀票数占比 × 组满分。
     *
     * @param qualified 得分率 ≥ rate 的票数
     * @param voters    总有效票数
     * @param groupMax  组满分（null/0→调用方应转 pending COUNT_RATIO_NO_MAXSCORE）
     */
    public static BigDecimal countRatio(int qualified, int voters, BigDecimal groupMax) {
        if (groupMax == null || groupMax.signum() == 0 || voters == 0) {
            return null;
        }
        BigDecimal ratio = BigDecimal.valueOf(qualified)
                .divide(BigDecimal.valueOf(voters), MC);
        return ratio.multiply(groupMax, MC);
    }

    /** 加权和/加权归一：Σ w·x / Σ w（全参与且 Σw=100 时即 /100） */
    public static BigDecimal weightedAverage(List<Weighted> items) {
        BigDecimal num = BigDecimal.ZERO;
        BigDecimal den = BigDecimal.ZERO;
        for (Weighted it : items) {
            if (it.value == null) {
                continue;
            }
            BigDecimal w = it.weight == null ? BigDecimal.ZERO : it.weight;
            num = num.add(w.multiply(it.value, MC));
            den = den.add(w);
        }
        if (den.signum() == 0) {
            return null;
        }
        return num.divide(den, MC);
    }

    public record Weighted(BigDecimal weight, BigDecimal value) {
    }

    /** 引擎边界统一取整（SCORE decimal(18,4)） */
    public static BigDecimal boundary(BigDecimal v) {
        return v == null ? null : v.setScale(SCORE_SCALE, RoundingMode.HALF_UP);
    }
}
