package org.farm2.perf.analysis.utils;

import org.farm2.perf.engine.aggr.BigDecimalMath;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 分析数值唯一边界：DECIMAL128 中间运算，接口四位小数 HALF_UP。 */
public final class PerfAnalysisNumbers {
    private PerfAnalysisNumbers() {
    }

    public static BigDecimal average(BigDecimal sum, long count) {
        if (sum == null || count <= 0) {
            return null;
        }
        return sum.divide(BigDecimal.valueOf(count), BigDecimalMath.MC)
                .setScale(BigDecimalMath.SCORE_SCALE, RoundingMode.HALF_UP);
    }

    /** 同精度均分相减；任一端缺失返回 null。 */
    public static BigDecimal delta(BigDecimal current, BigDecimal previous) {
        if (current == null || previous == null) {
            return null;
        }
        return current.subtract(previous, BigDecimalMath.MC)
                .setScale(BigDecimalMath.SCORE_SCALE, RoundingMode.HALF_UP);
    }

    /** 0~100 百分比；零分母是未知而非正常 0%。 */
    public static BigDecimal percentage(long count, long denominator) {
        if (denominator <= 0) {
            return null;
        }
        return BigDecimal.valueOf(count)
                .multiply(BigDecimal.valueOf(100), BigDecimalMath.MC)
                .divide(BigDecimal.valueOf(denominator), BigDecimalMath.MC)
                .setScale(4, RoundingMode.HALF_UP);
    }
}
