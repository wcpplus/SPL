package org.farm2.perf.engine.fn;

import com.googlecode.aviator.runtime.function.AbstractVariadicFunction;
import com.googlecode.aviator.runtime.type.AviatorBoolean;
import com.googlecode.aviator.runtime.type.AviatorLong;
import com.googlecode.aviator.runtime.type.AviatorNil;
import com.googlecode.aviator.runtime.type.AviatorObject;
import com.googlecode.aviator.runtime.type.AviatorRuntimeJavaType;
import com.googlecode.aviator.runtime.type.AviatorType;
import com.googlecode.aviator.exception.ExpressionRuntimeException;
import org.farm2.perf.engine.model.EngineInput;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 分档树条件函数（P3-F4，详设 §4.5/§11.3）：has_event/event_count/opt_value。
 *
 * <ul>
 *   <li>has_event(type[,key[,minLevel]])：事件行存在判定（变参重载），无事件=false；</li>
 *   <li>event_count(type[,key])：事件次数，无事件=0；</li>
 *   <li>opt_value(indkey,valuekey)：取选项型指标的<b>原始选项字符串</b>（算分环境选项叶=档分，
 *       资格判定要原值）。多票时返回多值类型 {@link OptValues}，语义"任一命中从严"：
 *       {@code ='x'} 任一票是 x 即真、{@code !='x'} 任一票是 x 即假；无值=nil
 *       （nil!='x'=true，即未填报不禁入——06 号黄金值口径）。</li>
 * </ul>
 *
 * <p>数据从⑨分档树 env 保留根读取：{@code __events}=List&lt;EventRow&gt;、
 * {@code __rawItems}=Map&lt;indkey,Map&lt;valuekey,List&lt;String&gt;&gt;&gt;。
 * gradeByScoreOnly 双跑时 __events 给空 List 即事件函数恒假/0，无需第二沙箱实例。
 *
 * <p>作用面（R42 拍板）：本刀函数仅注册可用、静态白名单闸只在 ENTER（树条件/名额资格）放行；
 * ⑥组分 FORMULA 的事件函数拆 F4 后小切片开闸（注册在同一沙箱，闸口在 PerfFormulaUtils）。
 *
 * @author farm2-perf
 */
public final class PerfGradeFunctions {

    /** 事件/选项函数名事实源（ENTER 作用域白名单=标量 7 函数+本 3 函数；保存闸据此静态校验） */
    public static final String HAS_EVENT = "has_event";
    public static final String EVENT_COUNT = "event_count";
    public static final String OPT_VALUE = "opt_value";
    public static final Set<String> NAMES = Set.of(HAS_EVENT, EVENT_COUNT, OPT_VALUE);

    /** env 保留根：标准化事件行 */
    public static final String ENV_EVENTS = "__events";
    /** env 保留根：{indkey:{valuekey:[原始选项字符串,…]}} */
    public static final String ENV_RAW_ITEMS = "__rawItems";

    private PerfGradeFunctions() {
    }

    public static void registerAll(com.googlecode.aviator.AviatorEvaluatorInstance instance) {
        instance.addFunction(new HasEventFunction());
        instance.addFunction(new EventCountFunction());
        instance.addFunction(new OptValueFunction());
    }

    /** 函数名→允许的参数个数区间（compile 不校元数，保存闸据此补静态校验） */
    public static int[] arityRange(String name) {
        return switch (name) {
            case HAS_EVENT -> new int[]{1, 3};
            case EVENT_COUNT -> new int[]{1, 2};
            case OPT_VALUE -> new int[]{2, 2};
            default -> null;
        };
    }

    @SuppressWarnings("unchecked")
    static List<EngineInput.EventRow> events(Map<String, Object> env) {
        Object v = env == null ? null : env.get(ENV_EVENTS);
        return v instanceof List<?> list ? (List<EngineInput.EventRow>) list : List.of();
    }

    static boolean eventMatches(EngineInput.EventRow ev, String type, String key, Integer minLevel) {
        if (ev == null || ev.getType() == null || !type.equals(ev.getType())) {
            return false;
        }
        if (key != null && !key.equals(ev.getKey())) {
            return false;
        }
        return minLevel == null || (ev.getLevel() != null && ev.getLevel() >= minLevel);
    }

    static String stringArg(AviatorObject arg, Map<String, Object> env, String fn, String label) {
        Object v = arg.getValue(env);
        if (v == null) {
            throw new ExpressionRuntimeException(fn + " 的" + label + "不能为 nil");
        }
        return v.toString();
    }

    static Integer intArg(AviatorObject arg, Map<String, Object> env, String fn, String label) {
        Object v = arg.getValue(env);
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.valueOf(v.toString().trim());
        } catch (NumberFormatException e) {
            throw new ExpressionRuntimeException(fn + " 的" + label + "须为整数:" + v);
        }
    }

    /** has_event(type[,key[,minLevel]]) */
    static final class HasEventFunction extends AbstractVariadicFunction {
        @Override
        public String getName() {
            return HAS_EVENT;
        }

        @Override
        public AviatorObject variadicCall(Map<String, Object> env, AviatorObject... args) {
            String type = stringArg(args[0], env, HAS_EVENT, "事件类型");
            String key = args.length >= 2 ? stringArg(args[1], env, HAS_EVENT, "事件标识") : null;
            Integer minLevel = args.length >= 3 ? intArg(args[2], env, HAS_EVENT, "最低等级") : null;
            for (EngineInput.EventRow ev : events(env)) {
                if (eventMatches(ev, type, key, minLevel)) {
                    return AviatorBoolean.TRUE;
                }
            }
            return AviatorBoolean.FALSE;
        }
    }

    /** event_count(type[,key]) */
    static final class EventCountFunction extends AbstractVariadicFunction {
        @Override
        public String getName() {
            return EVENT_COUNT;
        }

        @Override
        public AviatorObject variadicCall(Map<String, Object> env, AviatorObject... args) {
            String type = stringArg(args[0], env, EVENT_COUNT, "事件类型");
            String key = args.length >= 2 ? stringArg(args[1], env, EVENT_COUNT, "事件标识") : null;
            long n = 0;
            for (EngineInput.EventRow ev : events(env)) {
                if (eventMatches(ev, type, key, null)) {
                    n++;
                }
            }
            return AviatorLong.valueOf(n);
        }
    }

    /** opt_value(indkey,valuekey)：无值=nil；有值=多值类型（任一命中从严） */
    static final class OptValueFunction extends AbstractVariadicFunction {
        @Override
        public String getName() {
            return OPT_VALUE;
        }

        @Override
        @SuppressWarnings("unchecked")
        public AviatorObject variadicCall(Map<String, Object> env, AviatorObject... args) {
            String indkey = stringArg(args[0], env, OPT_VALUE, "指标键");
            String valuekey = stringArg(args[1], env, OPT_VALUE, "值键");
            Object raw = env == null ? null : env.get(ENV_RAW_ITEMS);
            List<String> values = List.of();
            if (raw instanceof Map<?, ?> byInd) {
                Object byVal = byInd.get(indkey);
                if (byVal instanceof Map<?, ?> m) {
                    Object list = m.get(valuekey);
                    if (list instanceof List<?> l) {
                        values = new ArrayList<>(l.size());
                        for (Object o : l) {
                            if (o != null) {
                                values.add(o.toString());
                            }
                        }
                    }
                }
            }
            return values.isEmpty() ? AviatorNil.NIL : new OptValues(values);
        }
    }

    /**
     * 选项原始值的多值 Aviator 类型（F4）。比较只接 String/nil：
     * 任一票等于右值串→相等（== 真、!= 假）；反向写法（字符串字面量在左）由保存闸静态拦截
     * （AviatorString 对非 String 类型的比较会静默返不相等）。
     */
    public static final class OptValues extends AviatorRuntimeJavaType {
        private final List<String> values;

        OptValues(List<String> values) {
            super(values);
            this.values = values;
        }

        @Override
        public AviatorType getAviatorType() {
            return AviatorType.JavaType;
        }

        @Override
        public Object getValue(Map<String, Object> env) {
            return values;
        }

        @Override
        public int compareEq(AviatorObject other, Map<String, Object> env) {
            Object v = other.getValue(env);
            if (v == null) {
                //opt_value(...) == nil：无值判定（values 非空才走到此类型，故恒不等）
                return 1;
            }
            if (v instanceof String s) {
                return values.contains(s) ? 0 : 1;
            }
            throw new ExpressionRuntimeException("opt_value() 只能与选项字符串或 nil 比较（==/!=），"
                    + "右值类型非法:" + v.getClass().getSimpleName());
        }
    }
}
