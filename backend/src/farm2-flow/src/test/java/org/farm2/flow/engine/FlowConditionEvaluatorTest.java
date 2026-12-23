package org.farm2.flow.engine;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 条件求值器：正常表达式、nil 语义、沙箱逃逸拦截、DoS 护栏、异常容错。
 */
class FlowConditionEvaluatorTest {

    private final FlowConditionEvaluator evaluator =
            new FlowConditionEvaluator(new FlowExpressionEngine());

    @Test
    void comparisonAndLogicWork() {
        Map<String, Object> env = Map.of("days", 3L, "reason", "年假");
        assertTrue(evaluator.evaluate("days > 1 && days <= 5", env));
        assertFalse(evaluator.evaluate("days > 10 || reason == '病假'", env));
        assertTrue(evaluator.evaluate("days == 3 ? true : false", env));
    }

    @Test
    void regexMatchWorks() {
        //不可变 Map 可直接传入（求值器内部在隔离帧执行，不就地回写捕获组）
        Map<String, Object> env = Map.of("title", "绩效评分 admin");
        assertTrue(evaluator.evaluate("title =~ /.*admin.*/ && title =~ /.*绩效.*/", env));
        assertFalse(evaluator.evaluate("title =~ /.*财务.*/", env));
    }

    @Test
    void evaluationDoesNotPolluteCallerEnv() {
        Map<String, Object> env = new java.util.HashMap<>(Map.of("title", "绩效评分 admin"));
        int sizeBefore = env.size();
        //带捕获组的正则匹配会向 Aviator env 回写匹配结果；调用方 env 不应被污染
        evaluator.evaluate("title =~ /(admin)/", env);
        evaluator.evaluate("tmp = 99; tmp > 0", env);
        assertEquals(sizeBefore, env.size());
        assertFalse(env.containsKey("tmp"));
    }

    @Test
    void isNullAndMissingPropertyWork() {
        //未定义根变量 → 异常按 false；is_null 可显式判空
        assertFalse(evaluator.evaluate("FLOW_X.f001 == 'x'", Map.of()));
        assertTrue(evaluator.evaluate("is_null(FLOW_X)", Map.of()));
        //根对象存在、嵌套属性缺失：nil 语义（不炸表达式）
        Map<String, Object> env = Map.of("FLOW_X", Map.of("f001", "x"));
        assertTrue(evaluator.evaluate("is_null(FLOW_X.f002)", env));
        assertFalse(evaluator.evaluate("is_null(FLOW_X.f001)", env));
    }

    @Test
    void builtinSeqFunctionsWork() {
        Map<String, Object> env = Map.of("nums", List.of(1, 2, 3));
        assertTrue(evaluator.evaluate("count(nums) == 3 && include(nums, 2)", env));
        assertFalse(evaluator.evaluate("include(nums, 9)", env));
    }

    @Test
    void emptyExpressionIsTrue() {
        assertTrue(evaluator.evaluate("", Map.of()));
        assertTrue(evaluator.evaluate(null, Map.of()));
    }

    @Test
    void nonBooleanResultIsFalse() {
        assertFalse(evaluator.evaluate("1 + 1", Map.of()));
    }

    @Test
    void syntaxErrorIsFalse() {
        assertFalse(evaluator.evaluate("days ===", Map.of("days", 1L)));
    }

    // -------- 发布/试编译同源语法闸 validateSyntax（只编译不执行） --------

    @Test
    void validateSyntaxAcceptsLegalExpression() {
        assertDoesNotThrow(() -> evaluator.validateSyntax(
                "FLOW_LEAVE_N1.days > 3 && sys.starterKey != \"admin\""));
        //含正则匹配与 is_null 函数的构建器产物也须通过
        assertDoesNotThrow(() -> evaluator.validateSyntax(
                "is_null(FLOW_X.f001) || !(title =~ /(?s).*驳回.*/)"));
    }

    @Test
    void validateSyntaxSkipsBlankExpression() {
        assertDoesNotThrow(() -> evaluator.validateSyntax(""));
        assertDoesNotThrow(() -> evaluator.validateSyntax("   "));
        assertDoesNotThrow(() -> evaluator.validateSyntax(null));
    }

    @Test
    void validateSyntaxThrowsUserFacingMessageOnBrokenSyntax() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> evaluator.validateSyntax("days > "));
        assertTrue(ex.getMessage().contains("条件表达式语法错误"));
    }

    @Test
    void validateSyntaxAcceptsHashHashLineComments() {
        //Aviator 表达式模式支持 ## 行注释（注释内含引号也合法）；前端静态闸须同口径放行
        assertDoesNotThrow(() -> evaluator.validateSyntax("a == 1 ## it's comment with quote"));
        assertDoesNotThrow(() -> evaluator.validateSyntax("## 整行注释\na > 0"));
        //块注释不支持（真机行为锁死，若引擎升级支持需同步前端扫描器）
        assertThrows(RuntimeException.class,
                () -> evaluator.validateSyntax("a > 0 /* block */"));
    }

    @Test
    void validateSyntaxDoesNotCheckVariableExistence() {
        //契约：编译期不查变量/函数存在性（发布闸对连线条件同口径——未定义变量与未注册函数
        //都在运行期由求值器按"条件不成立"容错，不阻断发布），只有真语法错误才拦
        assertDoesNotThrow(() -> evaluator.validateSyntax("notDefinedRoot.foo == 1"));
        assertDoesNotThrow(() -> evaluator.validateSyntax("notRegisteredFn(1) > 0"));
        assertThrows(RuntimeException.class,
                () -> evaluator.validateSyntax("(a > 1"));
    }

    // -------- 沙箱逃逸：一律拦截（结果 false），不得执行成功 --------

    @Test
    void newInstanceIsBlocked() {
        assertFalse(evaluator.evaluate("new java.lang.ProcessBuilder('calc') != nil", Map.of()));
    }

    @Test
    void staticMethodIsBlocked() {
        assertFalse(evaluator.evaluate("Runtime.getRuntime().availableProcessors() > 0", Map.of()));
    }

    @Test
    void useDirectiveIsBlocked() {
        assertFalse(evaluator.evaluate("use java.lang.Runtime; true", Map.of()));
    }

    @Test
    void infiniteLoopIsBlockedByMaxLoopCount() {
        //超循环抛错 → false，不能烧满 CPU
        assertFalse(evaluator.evaluate("while (true) { }", Map.of()));
    }
}
