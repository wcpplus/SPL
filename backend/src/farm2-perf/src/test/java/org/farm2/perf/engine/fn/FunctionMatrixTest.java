package org.farm2.perf.engine.fn;

import org.farm2.perf.engine.PerfEngines;
import org.farm2.perf.utils.PerfGitemJsonUtils;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * F4 函数白名单四副本作用域矩阵互锁（详设 §4.5"白名单引擎注册常量唯一源；副本互锁"）：
 * ROW（行模板）7 / CHILD·ITEM（组公式）7 / ENTER（树条件）10；
 * 三自定义函数元数；沙箱注册存在性（compile 不校函数存在性，这里用编译+注册双锁）。
 *
 * @author farm2-perf
 */
class FunctionMatrixTest {

    @SuppressWarnings("unchecked")
    private Set<String> privateSet(Class<?> clazz, String field) throws Exception {
        Field f = clazz.getDeclaredField(field);
        f.setAccessible(true);
        return (Set<String>) f.get(null);
    }

    @Test
    void matrixRowsItemAndEnter() throws Exception {
        Set<String> seven = Set.of("sum", "avg", "max", "min", "count", "if", "case_range");
        assertEquals(seven, PerfGitemJsonUtils.ROW_EXPR_FUNCS);
        //组公式两作用域共用 7 名（事件函数开闸拆 F4 后小切片）
        assertEquals(seven, privateSet(
                Class.forName("org.farm2.perf.utils.PerfFormulaUtils"), "FUNCTIONS"));
        //ENTER=7+事件/选项 3
        Set<String> enter = privateSet(
                Class.forName("org.farm2.perf.utils.PerfGradeUtils"), "ENTER_FUNCTIONS");
        assertEquals(10, enter.size());
        assertEquals(Set.of("sum", "avg", "max", "min", "count", "if", "case_range",
                "has_event", "event_count", "opt_value"), enter);
    }

    @Test
    void gradeFunctionArityRanges() {
        assertArrayEquals(new int[]{1, 3}, PerfGradeFunctions.arityRange("has_event"));
        assertArrayEquals(new int[]{1, 2}, PerfGradeFunctions.arityRange("event_count"));
        assertArrayEquals(new int[]{2, 2}, PerfGradeFunctions.arityRange("opt_value"));
    }

    @Test
    void gradeFunctionsRegisteredInSandbox() {
        //注册存在性（compile 不校函数存在性，此处显式编译通过即已注册）
        assertDoesNotThrow(() -> PerfEngines.get().compileChecked("has_event('X')"));
        assertDoesNotThrow(() -> PerfEngines.get().compileChecked("event_count('X','k') >= 1"));
        assertDoesNotThrow(() -> PerfEngines.get().compileChecked("opt_value('i','v') != 'x'"));
    }
}
