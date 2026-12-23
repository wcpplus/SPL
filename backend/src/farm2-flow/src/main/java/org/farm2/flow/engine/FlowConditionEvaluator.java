package org.farm2.flow.engine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 流程连线条件求值器（M4.2；v0.9.2 起 Aviator 沙箱实例统一由 {@link FlowExpressionEngine} 持有）。
 *
 * <p>条件表达式由流程设计者配置，按<b>不可信输入</b>对待；求值异常/超时/结果非布尔一律按不成立处理，
 * 不中断流转。无状态、线程安全。
 *
 * @author SPL
 */
@Component
public class FlowConditionEvaluator {
    private static final Logger log = LoggerFactory.getLogger(FlowConditionEvaluator.class);

    private final FlowExpressionEngine expressionEngine;

    public FlowConditionEvaluator(FlowExpressionEngine expressionEngine) {
        this.expressionEngine = expressionEngine;
    }

    /** 求值结果（value=是否成立；error=求值异常信息，正常求值为 null）——会签 CUSTOM 完成条件透传用 */
    public record EvalOutcome(boolean value, String error) {}

    /**
     * 求值连线条件（结果含异常信息；异常按不成立处理不中断流转）。
     */
    public EvalOutcome evaluateOutcome(String expression, Map<String, Object> env) {
        if (expression == null || expression.trim().isEmpty()) {
            return new EvalOutcome(true, null);
        }
        try {
            //shallow copy 一帧：Map.of 等不可变 env 可直接传入、业务 env 不被
            //表达式赋值/正则捕获污染；大对象按引用共享，复制成本仅 O(key数)。
            Map<String, Object> evalFrame = new HashMap<>(env == null ? Map.of() : env);
            Object result = expressionEngine.aviator().execute(expression, evalFrame, true);
            if (result instanceof Boolean b) {
                return new EvalOutcome(b, null);
            }
            log.warn("条件表达式未返回布尔值，按不成立处理: [{}] 实际类型={}",
                    expression, result == null ? "null" : result.getClass().getSimpleName());
            return new EvalOutcome(false, "未返回布尔值：" +
                    (result == null ? "null" : result.getClass().getSimpleName()));
        } catch (Throwable e) {
            //语法错误、未定义变量、超时、超循环等：记录后按不成立处理
            log.warn("条件表达式求值异常，按不成立处理: [{}] {}", expression, e.getMessage());
            return new EvalOutcome(false, e.getMessage());
        }
    }

    /**
     * 求值连线条件。
     *
     * @param expression Aviator 表达式；空表达式返回 true（防御口径，调用方已将空条件归为无条件边）
     * @param env        嵌套上下文（{@link FlowEnvBuilder} 产物）
     * @return 条件是否成立；表达式异常/超时/结果非布尔一律按不成立处理，不中断流转
     */
    public boolean evaluate(String expression, Map<String, Object> env) {
        return evaluateOutcome(expression, env).value();
    }

    /**
     * 发布期条件语法校验（与运行时共用同一沙箱实例，保证语法口径一致）。
     *
     * @param expression Aviator 表达式；空表达式跳过（视为无条件边）
     * @throws RuntimeException 语法不合法时抛出（message 面向用户）
     */
    public void validateSyntax(String expression) {
        if (expression == null || expression.trim().isEmpty()) {
            return;
        }
        try {
            expressionEngine.aviator().compile(expression, true);
        } catch (Throwable e) {
            throw new RuntimeException("条件表达式语法错误：「" + expression + "」 " + e.getMessage());
        }
    }

    /**
     * 提取表达式引用的变量名全集（编译产物 AST；供发布期变量根白名单校验，不用字符串 grep）。
     * 调用前应先 {@link #validateSyntax}；空表达式返回空集。
     */
    public java.util.Set<String> expressionVariables(String expression) {
        if (expression == null || expression.trim().isEmpty()) {
            return java.util.Set.of();
        }
        com.googlecode.aviator.Expression compiled =
                expressionEngine.aviator().compile(expression, true);
        List<String> names = compiled.getVariableNames();
        return names == null ? java.util.Set.of() : new java.util.HashSet<>(names);
    }
}
