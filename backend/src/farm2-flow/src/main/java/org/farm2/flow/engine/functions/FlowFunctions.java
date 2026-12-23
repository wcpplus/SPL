package org.farm2.flow.engine.functions;

import com.googlecode.aviator.AviatorEvaluatorInstance;
import com.googlecode.aviator.runtime.function.AbstractFunction;
import com.googlecode.aviator.runtime.function.AbstractVariadicFunction;
import com.googlecode.aviator.runtime.type.AviatorObject;
import com.googlecode.aviator.runtime.type.AviatorRuntimeJavaType;

import java.text.DecimalFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Map;

/**
 * 模板函数注册（8 个）：
 * 日期时间（dateNow/dateAdd/dateFmt/daysBetween）、字符串（concat/substr/len）、数字（numFmt）。
 *
 * <p>时间入参支持 14 位 yyyyMMddHHmmss（也容忍 8 位 yyyyMMdd，按当天 00:00:00）；
 * 函数异常（参数非法等）向上抛，由模板渲染兜底为"原样保留"。
 *
 * @author SPL
 */
public final class FlowFunctions {

    private static final DateTimeFormatter TIME14 =
            DateTimeFormatter.ofPattern("uuuuMMddHHmmss");
    private static final DateTimeFormatter DATE8 =
            DateTimeFormatter.ofPattern("uuuuMMdd");

    public static void registerAll(AviatorEvaluatorInstance instance) {
        instance.addFunction(new DateNowFunction());
        instance.addFunction(new DateAddFunction());
        instance.addFunction(new DateFmtFunction());
        instance.addFunction(new DaysBetweenFunction());
        instance.addFunction(new ConcatFunction());
        instance.addFunction(new SubstrFunction());
        instance.addFunction(new LenFunction());
        instance.addFunction(new NumFmtFunction());
    }

    /** 字符串 → LocalDateTime（14 位或 8 位） */
    static LocalDateTime parseTime(String text) {
        if (text == null) {
            throw new IllegalArgumentException("时间参数为空");
        }
        String t = text.trim();
        if (t.length() == 14) {
            return LocalDateTime.parse(t, TIME14);
        }
        if (t.length() == 8) {
            return LocalDate.parse(t, DATE8).atStartOfDay();
        }
        throw new IllegalArgumentException("时间须为 14 位 yyyyMMddHHmmss（或 8 位日期）：" + text);
    }

    // ---------------- 日期时间 ----------------

    /** dateNow()：当前时间 14 位字符串 */
    static final class DateNowFunction extends AbstractFunction {
        @Override
        public String getName() {
            return "dateNow";
        }

        @Override
        public AviatorObject call(Map<String, Object> env) {
            return AviatorRuntimeJavaType.valueOf(LocalDateTime.now().format(TIME14));
        }
    }

    /** dateAdd(time, n, unit)：unit 'd'天/'h'时/'m'分，n 正加负减 */
    static final class DateAddFunction extends AbstractFunction {
        @Override
        public String getName() {
            return "dateAdd";
        }

        @Override
        public AviatorObject call(Map<String, Object> env, AviatorObject time,
                                AviatorObject n, AviatorObject unit) {
            LocalDateTime t = parseTime(time.stringValue(env));
            long amount = ((Number) n.getValue(env)).longValue();
            String u = unit.stringValue(env);
            LocalDateTime result = switch (u) {
                case "d" -> t.plusDays(amount);
                case "h" -> t.plusHours(amount);
                case "m" -> t.plusMinutes(amount);
                default -> throw new IllegalArgumentException("unit 仅支持 d/h/m：" + u);
            };
            return AviatorRuntimeJavaType.valueOf(result.format(TIME14));
        }
    }

    /** dateFmt(time, pattern)：按 pattern 输出可读时间文本 */
    static final class DateFmtFunction extends AbstractFunction {
        @Override
        public String getName() {
            return "dateFmt";
        }

        @Override
        public AviatorObject call(Map<String, Object> env, AviatorObject time,
                                AviatorObject pattern) {
            LocalDateTime t = parseTime(time.stringValue(env));
            String p = pattern.stringValue(env);
            return AviatorRuntimeJavaType.valueOf(t.format(DateTimeFormatter.ofPattern(p)));
        }
    }

    /** daysBetween(t1, t2)：t2 − t1 的天数差 */
    static final class DaysBetweenFunction extends AbstractFunction {
        @Override
        public String getName() {
            return "daysBetween";
        }

        @Override
        public AviatorObject call(Map<String, Object> env, AviatorObject t1, AviatorObject t2) {
            long days = ChronoUnit.DAYS.between(
                    parseTime(t1.stringValue(env)), parseTime(t2.stringValue(env)));
            return AviatorRuntimeJavaType.valueOf(days);
        }
    }

    // ---------------- 字符串 ----------------

    /** concat(a, b, ...)：拼接所有参数（null 按空串） */
    static final class ConcatFunction extends AbstractVariadicFunction {
        @Override
        public String getName() {
            return "concat";
        }

        @Override
        public AviatorObject variadicCall(Map<String, Object> env, AviatorObject... args) {
            StringBuilder sb = new StringBuilder();
            for (AviatorObject arg : args) {
                Object v = arg.getValue(env);
                if (v != null) {
                    sb.append(v);
                }
            }
            return AviatorRuntimeJavaType.valueOf(sb.toString());
        }
    }

    /** substr(s, start[, end])：子串截取，end 省略取到末尾 */
    static final class SubstrFunction extends AbstractFunction {
        @Override
        public String getName() {
            return "substr";
        }

        @Override
        public AviatorObject call(Map<String, Object> env, AviatorObject s, AviatorObject start) {
            String text = s.stringValue(env);
            int b = ((Number) start.getValue(env)).intValue();
            return AviatorRuntimeJavaType.valueOf(text.substring(b));
        }

        @Override
        public AviatorObject call(Map<String, Object> env, AviatorObject s,
                                  AviatorObject start, AviatorObject end) {
            String text = s.stringValue(env);
            int b = ((Number) start.getValue(env)).intValue();
            int e = ((Number) end.getValue(env)).intValue();
            return AviatorRuntimeJavaType.valueOf(text.substring(b, e));
        }
    }

    /** len(s)：字符串长度 */
    static final class LenFunction extends AbstractFunction {
        @Override
        public String getName() {
            return "len";
        }

        @Override
        public AviatorObject call(Map<String, Object> env, AviatorObject s) {
            return AviatorRuntimeJavaType.valueOf(s.stringValue(env).length());
        }
    }

    // ---------------- 数字 ----------------

    /** numFmt(n, pattern)：按 pattern 格式化数字，如 numFmt(score, '0.00') */
    static final class NumFmtFunction extends AbstractFunction {
        @Override
        public String getName() {
            return "numFmt";
        }

        @Override
        public AviatorObject call(Map<String, Object> env, AviatorObject n, AviatorObject pattern) {
            Number number = (Number) n.getValue(env);
            DecimalFormat df = new DecimalFormat(pattern.stringValue(env));
            return AviatorRuntimeJavaType.valueOf(df.format(number));
        }
    }

    private FlowFunctions() {
    }
}
