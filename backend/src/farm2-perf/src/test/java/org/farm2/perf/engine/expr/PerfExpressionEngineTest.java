package org.farm2.perf.engine.expr;

import com.googlecode.aviator.Expression;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P3-F1 沙箱探针固化测试（详设 §4）：BigDecimal 双开关行为、三元惰性除零、
 * 方括号数组字面量拒绝、未注册函数编译可过（白名单正则是唯一拦截闸）、LRU 缓存。
 *
 * @author farm2-perf
 */
class PerfExpressionEngineTest {

    private final PerfExpressionEngine engine = new PerfExpressionEngine();

    private Map<String, Object> env(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    @Test
    void literalsStayBigDecimal() {
        Object r = engine.evaluate("1 + 0.5 * 3", Map.of());
        assertTrue(r instanceof BigDecimal, "字面量运算应保持 BigDecimal，实际=" + r.getClass());
        assertEquals(0, new BigDecimal("2.5").compareTo((BigDecimal) r));
    }

    @Test
    void envDecimalArithmeticStaysDecimal() {
        Object r = engine.evaluate("{grp.u001.total} * 0.7",
                env("grp", Map.of("u001", Map.of("total", new BigDecimal("80")))));
        assertTrue(r instanceof BigDecimal, "嵌套 Map 坐标运算应为 BigDecimal");
        assertEquals(0, new BigDecimal("56.0").compareTo((BigDecimal) r));
    }

    @Test
    void divisionUsesDecimal128Precision() {
        Object r = engine.evaluate("10 / 3", Map.of());
        assertTrue(r instanceof BigDecimal);
        //DECIMAL128：34 位有效数字
        assertEquals(34, ((BigDecimal) r).precision());
    }

    @Test
    void ternaryIsLazyAndProtectsDivisionByZero() {
        //if 门面翻译为三元：x==0 时不求值 100/x（Aviator 相等为 ==，单 = 是赋值）
        Object r = engine.evaluate("if(x == 0, 0, 100 / x)", env("x", BigDecimal.ZERO));
        assertEquals(0, ((BigDecimal) r).compareTo(BigDecimal.ZERO));
        Object r2 = engine.evaluate("if(x == 0, 0, 100 / x)", env("x", new BigDecimal("10")));
        assertEquals(0, new BigDecimal("10").compareTo((BigDecimal) r2));
    }

    @Test
    void scalarFunctionsWork() {
        assertEquals(0, new BigDecimal("30").compareTo((BigDecimal)
                engine.evaluate("sum(a,b,c)", env("a", bd(10), "b", bd(15), "c", bd(5)))));
        assertEquals(0, new BigDecimal("10").compareTo((BigDecimal)
                engine.evaluate("avg(a,b)", env("a", bd(8), "b", bd(12)))));
        assertEquals(0, new BigDecimal("15").compareTo((BigDecimal)
                engine.evaluate("max(a,b)", env("a", bd(15), "b", bd(8)))));
        assertEquals(0, new BigDecimal("8").compareTo((BigDecimal)
                engine.evaluate("min(a,b)", env("a", bd(15), "b", bd(8)))));
        assertEquals(2L, engine.evaluate("count(a,b,c)", env("a", bd(1), "b", null, "c", bd(3))));
        assertEquals(0L, engine.evaluate("count()", Map.of()));
    }

    @Test
    void caseRangeLadder() {
        String f = "case_range(x, 0, 0.9, 0.95, 1, 1)";
        assertEquals(0, new BigDecimal("0").compareTo((BigDecimal) engine.evaluate(f, env("x", bd("0.5")))));
        assertEquals(0, new BigDecimal("0.95").compareTo((BigDecimal) engine.evaluate(f, env("x", bd("0.9")))));
        assertEquals(0, new BigDecimal("0.95").compareTo((BigDecimal) engine.evaluate(f, env("x", bd("0.99")))));
        assertEquals(0, new BigDecimal("1").compareTo((BigDecimal) engine.evaluate(f, env("x", bd("1")))));
        //运行时阈值非递增报错
        assertThrows(RuntimeException.class, () ->
                engine.evaluate("case_range(x,0,0.9,0.95,0.8,1)", env("x", bd("0.5"))));
        //x 缺失（nil）快速失败
        assertThrows(RuntimeException.class, () -> engine.evaluate(f, Map.of()));
    }

    @Test
    void compileRejectsBadSyntaxWithChineseMessage() {
        FormulaSyntaxException ex = assertThrows(FormulaSyntaxException.class,
                () -> engine.compileChecked("1 +"));
        assertTrue(ex.getMessage().contains("公式表达式不合法"));
        //方括号数组字面量（旧 case_range 写法）沙箱不支持
        assertThrows(FormulaSyntaxException.class,
                () -> engine.compileChecked("case_range(x,[0,60],[10,80])"));
        //case_range 奇数参（旧位置形态）元数静态拦
        FormulaSyntaxException arity = assertThrows(FormulaSyntaxException.class,
                () -> engine.compileChecked("case_range(x, 0.9, 0.95, 1, 1)"));
        assertTrue(arity.getMessage().contains("case_range 参数个数非法"));
    }

    @Test
    void unknownFunctionCompilesButWhitelistIsCallerGate() {
        //探针实证：Aviator compile 不校函数存在性——所以 PerfFormulaUtils 的 FN 正则闸不可删
        assertDoesNotThrow(() -> engine.aviator().compile("nope(1,2)", true));
        //compile 也不校函数元数：case_range 错元数是翻译层静态拦（compileChecked 必拦）
        assertDoesNotThrow(() -> engine.aviator().compile("case_range(x,1)", true));
        FormulaSyntaxException ex = assertThrows(FormulaSyntaxException.class,
                () -> engine.compileChecked("case_range(x,1)"));
        assertTrue(ex.getMessage().contains("case_range"));
    }

    @Test
    void compileCacheReturnsSameExpression() {
        engine.clearCache();
        Expression e1 = engine.compileChecked("{grp.a.total} + 1");
        Expression e2 = engine.compileChecked("{grp.a.total} + 1");
        assertSame(e1, e2);
    }

    @Test
    void formulaWithCoordsCompiles() {
        //坐标在编译期只是未绑定变量名，存在性由 P2 正则/Validator 负责
        assertNotNull(engine.compileChecked(
                "{grp.unit.item.i001.vn} / {grp.unit.item.i001.vn.targetval} * 100"));
        assertNotNull(engine.compileChecked("{row.qty_score} * {row.weight}"));
    }

    @Test
    void valueAttrCoordsReachFlatKeyEnv() {
        //回归探针实证：属性坐标经翻译层方括号改写后，命中 env 的 valuekey.attr 扁平键（点分层级会断链取 null）
        Map<String, Object> ia = new HashMap<>();
        ia.put("vn", new BigDecimal("90"));
        ia.put("vn.targetval", new BigDecimal("100"));
        Map<String, Object> scoreEnv = env("grp", Map.of("unit", Map.of("item", Map.of("ia", ia))));
        Object r = engine.evaluate(
                "{grp.unit.item.ia.vn} / {grp.unit.item.ia.vn.targetval} * 100", scoreEnv);
        assertTrue(r instanceof BigDecimal, "属性坐标应参与 BigDecimal 运算，实际=" + r);
        assertEquals(0, new BigDecimal("90").compareTo((BigDecimal) r));

        //行模板属性坐标同构：if 条件能取到目标值，走 true 分支
        Map<String, Object> row = new HashMap<>();
        row.put("qty", new BigDecimal("120"));
        row.put("qty.targetval", new BigDecimal("100"));
        Object r2 = engine.evaluate("if({row.qty} >= {row.qty.targetval}, 100, 0)", env("row", row));
        assertEquals(0, new BigDecimal("100").compareTo((BigDecimal) r2));
    }

    private BigDecimal bd(Object s) {
        return new BigDecimal(s.toString());
    }
}
