package org.farm2.perf.engine.aggr;

import java.math.BigDecimal;
import java.util.List;

/**
 * INSTAGGR 实例集聚合纯函数（P3 §6）：引用组/引用参数对被引项目周期实例根组总分的聚合。
 * 引擎算引用行分（10 号 last 夹具）与 P4 实例解析供给共用；last 要求输入按时序有序。
 *
 * @author farm2-perf
 */
public final class InstAggrs {

    private InstAggrs() {
    }

    public static BigDecimal apply(String instaggr, List<BigDecimal> scores) {
        if (scores == null || scores.isEmpty()) {
            return null;
        }
        return switch (instaggr == null ? "avg" : instaggr) {
            case "avg" -> BigDecimalMath.avg(scores);
            case "sum" -> BigDecimalMath.sum(scores);
            case "max" -> BigDecimalMath.max(scores);
            case "min" -> BigDecimalMath.min(scores);
            //last：周期窗口内最后一个实例（调用方保证按时序有序）
            case "last" -> scores.get(scores.size() - 1);
            default -> throw new IllegalStateException("非法实例聚合方式: " + instaggr);
        };
    }
}
