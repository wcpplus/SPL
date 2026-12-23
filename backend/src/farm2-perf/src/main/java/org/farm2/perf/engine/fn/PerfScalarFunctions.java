package org.farm2.perf.engine.fn;

import com.googlecode.aviator.AviatorEvaluatorInstance;
import com.googlecode.aviator.runtime.function.AbstractVariadicFunction;
import com.googlecode.aviator.runtime.type.AviatorDecimal;
import com.googlecode.aviator.runtime.type.AviatorLong;
import com.googlecode.aviator.runtime.type.AviatorObject;
import com.googlecode.aviator.runtime.type.AviatorRuntimeJavaType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 绩效公式标量函数（P3 §4.5）：sum/avg/max/min/count/case_range。
 *
 * <ul>
 *   <li>全部 BigDecimal 口径（沙箱开 ALWAYS_PARSE_*_INTO_DECIMAL，env 叶值也由 EnvBuilder 保证 BigDecimal）；
 *       入参遇到 Double/Float 视为装配违例；Long 仅 rank/计数等整型上下文允许；</li>
 *   <li>nil 口径：sum/avg/max/min 必填参为 nil → 抛缺失错误（F2 引擎在调用前可先定位坐标，
 *       异常消息由引擎层再包中文坐标）；count 豁免 nil（数非空）；case_range 的 x 必填非 nil；</li>
 *   <li>if 不注册（翻译层转三元）；trimmean/median/count_ratio 是集合策略不进公式。</li>
 * </ul>
 *
 * @author farm2-perf
 */
public final class PerfScalarFunctions {

    private PerfScalarFunctions() {
    }

    public static void registerAll(AviatorEvaluatorInstance instance) {
        instance.addFunction(new SumFunction());
        instance.addFunction(new AvgFunction());
        instance.addFunction(new MaxFunction());
        instance.addFunction(new MinFunction());
        instance.addFunction(new CountFunction());
        instance.addFunction(new CaseRangeFunction());
    }

    /** 取 BigDecimal（nil=null；Long 提升；Double 拒绝） */
    static BigDecimal decimal(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof BigDecimal bd) {
            return bd;
        }
        if (v instanceof Number n) {
            if (v instanceof Double || v instanceof Float) {
                throw new IllegalStateException("公式数值退化为浮点（double/float），请检查 env 装配: " + v);
            }
            return new BigDecimal(n.toString());
        }
        if (v instanceof AviatorObject ao) {
            return decimal(ao.getValue(null));
        }
        //字符串形态数字（比较/阈值字面量理论上已被编译为 Decimal，此处兜底）
        try {
            return new BigDecimal(v.toString());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("公式参数不是数值: " + v);
        }
    }

    private abstract static class NumericVariadic extends AbstractVariadicFunction {
        @Override
        public AviatorObject variadicCall(Map<String, Object> env, AviatorObject... args) {
            List<BigDecimal> vals = new ArrayList<>(args.length);
            for (AviatorObject arg : args) {
                BigDecimal d = decimal(arg.getValue(env));
                if (d != null) {
                    vals.add(d);
                }
            }
            if (vals.isEmpty()) {
                throw new IllegalStateException("函数 " + getName() + " 至少需要 1 个非空数值参数");
            }
            return AviatorRuntimeJavaType.valueOf(apply(vals));
        }

        abstract BigDecimal apply(List<BigDecimal> vals);
    }

    static final class SumFunction extends NumericVariadic {
        @Override
        public String getName() {
            return "sum";
        }

        @Override
        BigDecimal apply(List<BigDecimal> vals) {
            return vals.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    static final class AvgFunction extends NumericVariadic {
        @Override
        public String getName() {
            return "avg";
        }

        @Override
        BigDecimal apply(List<BigDecimal> vals) {
            BigDecimal sum = vals.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            return sum.divide(BigDecimal.valueOf(vals.size()), java.math.MathContext.DECIMAL128);
        }
    }

    static final class MaxFunction extends NumericVariadic {
        @Override
        public String getName() {
            return "max";
        }

        @Override
        BigDecimal apply(List<BigDecimal> vals) {
            return vals.stream().max(BigDecimal::compareTo).orElseThrow();
        }
    }

    static final class MinFunction extends NumericVariadic {
        @Override
        public String getName() {
            return "min";
        }

        @Override
        BigDecimal apply(List<BigDecimal> vals) {
            return vals.stream().min(BigDecimal::compareTo).orElseThrow();
        }
    }

    /** count：非空参数计数（nil 豁免）；零参=0 */
    static final class CountFunction extends AbstractVariadicFunction {
        @Override
        public String getName() {
            return "count";
        }

        @Override
        public AviatorObject variadicCall(Map<String, Object> env, AviatorObject... args) {
            long n = 0;
            for (AviatorObject arg : args) {
                if (arg.getValue(env) != null) {
                    n++;
                }
            }
            return AviatorLong.valueOf(n);
        }
    }

    /**
     * case_range(x, v0, t1, v1, t2, v2, …, tn, vn)：左闭右开阶梯，阈值严格升序。
     * x&lt;t1→v0；tk≤x&lt;t(k+1)→vk；x≥tn→vn。阈值/值均 BigDecimal，运行时校验递增。
     */
    static final class CaseRangeFunction extends AbstractVariadicFunction {
        @Override
        public String getName() {
            return "case_range";
        }

        @Override
        public AviatorObject variadicCall(Map<String, Object> env, AviatorObject... args) {
            if (args.length < 4 || (args.length - 2) % 2 != 0) {
                throw new IllegalStateException("case_range 参数个数非法（至少 4 个、除 x 外成对出现），实际 "
                        + args.length + " 个");
            }
            BigDecimal x = decimal(args[0].getValue(env));
            if (x == null) {
                throw new IllegalStateException("case_range 的输入值缺失（nil）");
            }
            BigDecimal[] thresholds = new BigDecimal[(args.length - 2) / 2];
            BigDecimal[] values = new BigDecimal[thresholds.length + 1];
            values[0] = requireDecimal(args[1].getValue(env), "低值 v0");
            for (int i = 0; i < thresholds.length; i++) {
                thresholds[i] = requireDecimal(args[2 + 2 * i].getValue(env), "阈值 t" + (i + 1));
                values[i + 1] = requireDecimal(args[3 + 2 * i].getValue(env), "映射值 v" + (i + 1));
                if (i > 0 && thresholds[i].compareTo(thresholds[i - 1]) <= 0) {
                    throw new IllegalStateException("case_range 阈值须严格递增：t" + i + "=" + thresholds[i - 1]
                            + "，t" + (i + 1) + "=" + thresholds[i]);
                }
            }
            for (int i = 0; i < thresholds.length; i++) {
                if (x.compareTo(thresholds[i]) < 0) {
                    return AviatorDecimal.valueOf(values[i]);
                }
            }
            return AviatorDecimal.valueOf(values[values.length - 1]);
        }

        private BigDecimal requireDecimal(Object v, String label) {
            BigDecimal d = decimal(v);
            if (d == null) {
                throw new IllegalStateException("case_range 的" + label + "缺失（nil）");
            }
            return d;
        }
    }
}
