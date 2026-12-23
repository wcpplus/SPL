package org.farm2.perf.engine.expr;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R47 公式实例化（PerfFormulaTracer）纯函数测试：
 * 坐标替换实际值、嵌套路径、缺失标记、引号内花括号保留。
 *
 * @author farm2-perf
 */
class PerfFormulaTracerTest {

    private Map<String, Object> env() {
        Map<String, Object> g005 = new LinkedHashMap<>();
        g005.put("total", new BigDecimal("94.95"));
        g005.put("weight", new BigDecimal("80"));
        Map<String, Object> grp = new LinkedHashMap<>();
        grp.put("g005", g005);
        Map<String, Object> sheet = Map.of("coef", new BigDecimal("1.1"));
        Map<String, Object> env = new LinkedHashMap<>();
        env.put("grp", grp);
        env.put("sheet", sheet);
        return env;
    }

    @Test
    void bindsCoordinatesToActualValues() {
        String formula = "({grp.g005.total}*{grp.g005.weight}/100)*{sheet.coef}";
        String bound = PerfFormulaTracer.bind(formula, env());
        assertEquals("(94.95*80/100)*1.1", bound);
    }

    @Test
    void missingCoordinateRendersMarker() {
        String bound = PerfFormulaTracer.bind("{grp.g007.total}+1", env());
        assertEquals(PerfFormulaTracer.MISSING + "+1", bound);
        assertTrue(bound.contains("未出分"));
    }

    @Test
    void explicitNullValueRendersMarker() {
        Map<String, Object> grp = new LinkedHashMap<>();
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("total", null);
        grp.put("g9", node);
        String bound = PerfFormulaTracer.bind("{grp.g9.total}", Map.of("grp", grp));
        assertEquals(PerfFormulaTracer.MISSING, bound);
    }

    @Test
    void bracesInsideQuotedStringArePreserved() {
        String formula = "if({sheet.coef}>1,\"{literal} keep\",0)";
        String bound = PerfFormulaTracer.bind(formula, env());
        assertTrue(bound.contains("\"{literal} keep\""), "实际=" + bound);
        assertTrue(bound.contains("1.1"));
        assertFalse(bound.contains(PerfFormulaTracer.MISSING));
    }

    @Test
    void nonBraceTextPassesThrough() {
        assertEquals("1 + 2", PerfFormulaTracer.bind("1 + 2", Map.of()));
    }

    @Test
    void bindsScoreFormulaValueAttrFlatKeys() {
        //仿 PerfEnvBuilder.scoreFormula：INDKEY Map 内含值标量与 valuekey.attr 扁平键
        Map<String, Object> ia = new LinkedHashMap<>();
        ia.put("vn", new BigDecimal("90"));
        ia.put("vn.targetval", new BigDecimal("100"));
        Map<String, Object> env = new LinkedHashMap<>();
        env.put("grp", Map.of("unit", Map.of("item", Map.of("ia", ia))));
        assertEquals("90 / 100 * 100",
                PerfFormulaTracer.bind(
                        "{grp.unit.item.ia.vn} / {grp.unit.item.ia.vn.targetval} * 100", env));
    }

    @Test
    void bindsRowValueAttrFlatKeys() {
        //仿 PerfEnvBuilder.row：row Map 内含 valuekey 标量与 valuekey.attr 扁平键
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("qty", new BigDecimal("80"));
        row.put("qty.targetval", new BigDecimal("100"));
        assertEquals("80 >= 100",
                PerfFormulaTracer.bind("{row.qty} >= {row.qty.targetval}", Map.of("row", row)));
    }

    @Test
    void missingAttrFlatKeyRendersMarker() {
        //只有值标量、没有属性键：属性坐标显未出分，普通值坐标不受影响
        Map<String, Object> ia = new LinkedHashMap<>();
        ia.put("vn", new BigDecimal("90"));
        Map<String, Object> env = new LinkedHashMap<>();
        env.put("grp", Map.of("unit", Map.of("item", Map.of("ia", ia))));
        assertEquals(PerfFormulaTracer.MISSING,
                PerfFormulaTracer.bind("{grp.unit.item.ia.vn.targetval}", env));
        assertEquals("90", PerfFormulaTracer.bind("{grp.unit.item.ia.vn}", env));
    }
}
