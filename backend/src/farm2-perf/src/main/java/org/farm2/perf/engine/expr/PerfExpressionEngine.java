package org.farm2.perf.engine.expr;

import com.googlecode.aviator.AviatorEvaluator;
import com.googlecode.aviator.AviatorEvaluatorInstance;
import com.googlecode.aviator.Feature;
import com.googlecode.aviator.Options;
import com.googlecode.aviator.Expression;
import org.farm2.perf.engine.fn.PerfScalarFunctions;

import java.math.MathContext;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 绩效公式 Aviator 沙箱（P3-F1，详设 §4.4；纪律照 farm2-flow FlowExpressionEngine:49-77，
 * 但<b>容错口径相反</b>：flow 模板渲染吞异常原样保留，绩效算分任何语法/缺失错误都快速失败）。
 *
 * <ul>
 *   <li>Feature 白名单：FullFeatures 移除 NewInstance/StaticMethods/StaticFields/Module/Use/InternalVars；</li>
 *   <li>ALLOWED_CLASS_SET/ASSIGNABLE_ALLOWED_CLASS_SET 双空类集；</li>
 *   <li>DoS 护栏：MAX_LOOP_COUNT=10000、EVAL_TIMEOUT_MS=1000；</li>
 *   <li>NIL_WHEN_PROPERTY_NOT_FOUND=true（取可选属性），但运算出口遇 nil 由引擎层快速失败；</li>
 *   <li>BigDecimal：字面量双开关（浮点/整数都入 BigDecimal）+ MATH_CONTEXT=DECIMAL128，
 *       不开则 BigDecimal×double 字面量退化为 Double（探针实证）；</li>
 *   <li>编译缓存：自带 synchronized LinkedHashMap LRU，key=<b>用户原文公式</b>、value=翻译后 Expression，
 *       内部 compile(译文,false)，避免 Aviator 文本缓存与译文双缓存；</li>
 *   <li>零 Spring，经 {@link PerfEngines#get()} holder 单例给 utils 静态层调用。</li>
 * </ul>
 *
 * @author farm2-perf
 */
public class PerfExpressionEngine {

    private static final long MAX_LOOP_COUNT = 10_000L;
    private static final long EVAL_TIMEOUT_MS = 1_000L;
    /** 编译缓存上限（周期批量重算命中率高） */
    private static final int COMPILE_CACHE_MAX = 2_000;

    private final AviatorEvaluatorInstance aviator;
    private final PerfFormulaTranslator translator = new PerfFormulaTranslator();

    /** key=用户原文；access 经 synchronized(this) 保护 */
    private final LinkedHashMap<String, Expression> compileCache =
            new LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Expression> eldest) {
                    return size() > COMPILE_CACHE_MAX;
                }
            };

    public PerfExpressionEngine() {
        AviatorEvaluatorInstance instance = AviatorEvaluator.newInstance();

        Set<Feature> features = new HashSet<>(Feature.getFullFeatures());
        features.remove(Feature.NewInstance);
        features.remove(Feature.StaticMethods);
        features.remove(Feature.StaticFields);
        features.remove(Feature.Module);
        features.remove(Feature.Use);
        features.remove(Feature.InternalVars);
        instance.setOption(Options.FEATURE_SET, features);

        instance.setOption(Options.ALLOWED_CLASS_SET, Collections.emptySet());
        instance.setOption(Options.ASSIGNABLE_ALLOWED_CLASS_SET, Collections.emptySet());

        instance.setOption(Options.MAX_LOOP_COUNT, MAX_LOOP_COUNT);
        instance.setOption(Options.EVAL_TIMEOUT_MS, EVAL_TIMEOUT_MS);
        instance.setOption(Options.NIL_WHEN_PROPERTY_NOT_FOUND, true);

        //BigDecimal 宪章：所有字面量入 Decimal，中间运算 34 位有效数字
        instance.setOption(Options.ALWAYS_PARSE_FLOATING_POINT_NUMBER_INTO_DECIMAL, true);
        instance.setOption(Options.ALWAYS_PARSE_INTEGRAL_NUMBER_INTO_DECIMAL, true);
        instance.setOption(Options.MATH_CONTEXT, MathContext.DECIMAL128);

        PerfScalarFunctions.registerAll(instance);
        //F4：分档树条件函数（has_event/event_count/opt_value）。注册后全沙箱可编译，
        //作用面由各保存闸的函数白名单控制：ENTER（树条件）放行，组 FORMULA 闸口拆 F4 后小切片
        org.farm2.perf.engine.fn.PerfGradeFunctions.registerAll(instance);
        this.aviator = instance;
    }

    /**
     * 静态编译校验（E5/保存期）：翻译→case_range 元数→Aviator compile；不执行、不需要 env。
     * 任何错误包成中文 {@link FormulaSyntaxException}（不抛 Aviator 英文异常给用户）。
     */
    public Expression compileChecked(String userFormula) {
        if (userFormula == null || userFormula.isBlank()) {
            throw new FormulaSyntaxException("公式为空");
        }
        String translated;
        try {
            translated = translator.translate(userFormula);
            translator.validateCaseRangeArity(userFormula);
        } catch (FormulaSyntaxException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new FormulaSyntaxException("公式翻译失败：" + e.getMessage() + snippet(userFormula));
        }
        synchronized (compileCache) {
            Expression cached = compileCache.get(userFormula);
            if (cached != null) {
                return cached;
            }
        }
        try {
            //cached=false：不套 Aviator 自带文本缓存（LRU 自管）
            Expression expression = aviator.compile(translated, false);
            synchronized (compileCache) {
                compileCache.put(userFormula, expression);
            }
            return expression;
        } catch (Throwable e) {
            throw new FormulaSyntaxException("公式表达式不合法（请检查括号配对、运算符、函数参数写法）："
                    + e.getMessage() + snippet(userFormula));
        }
    }

    /** 求值（F2 起使用）：env 叶值须全 BigDecimal/嵌套 Map；nil/除零等运行时错误由调用方包坐标 */
    public Object evaluate(String userFormula, Map<String, Object> env) {
        Expression expression = compileChecked(userFormula);
        return expression.execute(env == null ? Map.of() : env);
    }

    /** 清空编译缓存（测试用） */
    public void clearCache() {
        synchronized (compileCache) {
            compileCache.clear();
        }
    }

    /** 共享 Aviator 实例（探针/高级场景） */
    public AviatorEvaluatorInstance aviator() {
        return aviator;
    }

    private String snippet(String formula) {
        String s = formula.strip();
        if (s.length() <= 80) {
            return "（公式：" + s + "）";
        }
        return "（公式前 80 字：" + s.substring(0, 80) + "…）";
    }
}
