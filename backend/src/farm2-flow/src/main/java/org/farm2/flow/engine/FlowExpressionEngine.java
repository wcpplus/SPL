package org.farm2.flow.engine;

import com.googlecode.aviator.AviatorEvaluator;
import com.googlecode.aviator.AviatorEvaluatorInstance;
import com.googlecode.aviator.Feature;
import com.googlecode.aviator.Options;
import com.googlecode.aviator.runtime.function.AbstractFunction;
import com.googlecode.aviator.runtime.type.AviatorBoolean;
import com.googlecode.aviator.runtime.type.AviatorObject;
import org.farm2.flow.engine.functions.FlowFunctions;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 流程表达式引擎（v0.9.2）：共享一个 Aviator 沙箱实例，供
 * <ul>
 *   <li>连线条件求值（{@link FlowConditionEvaluator}）；</li>
 *   <li>模板渲染（{@link FlowTitleRenderer}）：每个 {@code {...}} 作为 Aviator 表达式求值。</li>
 * </ul>
 *
 * <p>安全口径：特性白名单（移除反射/类访问等特性）+ 空类白名单双保险 +
 * DoS 护栏（循环上限、求值超时）；函数只开放 {@link FlowFunctions} 注册的安全函数。
 *
 * @author SPL
 */
@Component
public class FlowExpressionEngine {

    /** 单次求值循环最大迭代数（防死循环烧 CPU） */
    private static final long MAX_LOOP_COUNT = 10_000L;
    /** 单次求值最长毫秒（防长尾表达式卡住线程） */
    private static final long EVAL_TIMEOUT_MS = 1_000L;

    /**
     * 模板占位符：{} 内为任意 Aviator 表达式。
     * 不允许表达式中再出现 {}（本系统函数无需字面大括号）；字面 JSON 块含嵌套大括号时整体不匹配、原样保留。
     */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]*)}");

    private final AviatorEvaluatorInstance aviator = createSandboxedAviator();

    private static AviatorEvaluatorInstance createSandboxedAviator() {
        AviatorEvaluatorInstance instance = AviatorEvaluator.newInstance();

        //特性白名单：全量特性中移除可触达 Java 运行时的危险特性
        Set<Feature> features = new HashSet<>(Feature.getFullFeatures());
        features.remove(Feature.NewInstance);
        features.remove(Feature.StaticMethods);
        features.remove(Feature.StaticFields);
        features.remove(Feature.Module);
        features.remove(Feature.Use);
        features.remove(Feature.InternalVars);//禁 __env__ 内建变量（会把整个上下文渲染进输出，无使用场景）
        instance.setOption(Options.FEATURE_SET, features);

        //类白名单双保险：即使危险特性被绕过，也无法加载/赋值任何 Java 类
        instance.setOption(Options.ALLOWED_CLASS_SET, Collections.emptySet());
        instance.setOption(Options.ASSIGNABLE_ALLOWED_CLASS_SET, Collections.emptySet());

        //DoS 护栏：循环上限 + 求值超时
        instance.setOption(Options.MAX_LOOP_COUNT, MAX_LOOP_COUNT);
        instance.setOption(Options.EVAL_TIMEOUT_MS, EVAL_TIMEOUT_MS);

        //嵌套属性缺失返回 nil
        instance.setOption(Options.NIL_WHEN_PROPERTY_NOT_FOUND, true);

        //安全函数：is_null（前端条件构建器依赖）+ 模板函数 8 个
        instance.addFunction(isNullFunction());
        FlowFunctions.registerAll(instance);
        return instance;
    }

    /** 共享沙箱实例（条件求值器直接用它编译/执行） */
    public AviatorEvaluatorInstance aviator() {
        return aviator;
    }

    /**
     * 渲染模板：每个 {表达式} 求值后转文本替换。
     *
     * <p>口径：
     * <ul>
     *   <li>未绑定变量一律按 nil（渲染为空串）；</li>
     *   <li>表达式语法/求值失败 → 该 {@code {...}} 原样保留（兼容 AI 提示词内字面 JSON 大括号）；</li>
     *   <li>明细包装 Map → 「共 N 行」；null → 空串；其余 String.valueOf。</li>
     * </ul>
     */
    public String renderTemplate(String template, Map<String, Object> env) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String expression = matcher.group(1).trim();
            String replacement;
            if (expression.isEmpty()) {
                replacement = matcher.group(0);//"{}" 原样保留
            } else {
                replacement = evaluateForText(expression, env, matcher.group(0));
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** 求单段表达式并转展示文本；任何失败 → fallback 原文 */
    private String evaluateForText(String expression, Map<String, Object> env, String fallback) {
        try {
            //HashMap 帧：已绑定键正常值；缺失键 get→null，Aviator 按 nil 处理（渲染为空串）
            Map<String, Object> frame = new HashMap<>(env);
            Object result = aviator.execute(expression, frame, true);
            return toDisplay(result);
        } catch (Throwable e) {
            //语法/求值失败 → 占位原样保留
            return fallback;
        }
    }

    /** 值 → 可展示文本：null→空；明细包装→「共 N 行」；其余→字符串 */
    private String toDisplay(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Map<?, ?> map
                && map.containsKey("list") && map.containsKey("count") && map.containsKey("sum")) {
            return "共 " + map.get("count") + " 行";
        }
        return String.valueOf(value);
    }

    /** is_null 函数（与 aiflow 蓝本同名，前端条件构建器依赖） */
    private static AbstractFunction isNullFunction() {
        return new AbstractFunction() {
            @Override
            public String getName() {
                return "is_null";
            }

            @Override
            public AviatorObject call(Map<String, Object> env, AviatorObject arg) {
                return AviatorBoolean.valueOf(arg.getValue(env) == null);
            }
        };
    }
}
