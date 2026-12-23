package org.farm2.perf.engine.expr;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * P3-F1 翻译层：去花括号、if→三元字符扫描、case_range 元数静态校验。
 *
 * @author farm2-perf
 */
class PerfFormulaTranslatorTest {

    private final PerfFormulaTranslator t = new PerfFormulaTranslator();

    @Test
    void rejectsGluedVariableBoundary() {
        //真机实踩：去花括号后与相邻文本粘成合法变量名，Aviator 静默编译通过、运行期取 nil
        assertThrows(FormulaSyntaxException.class, () -> t.translate("{rank}111sadfasdf"));
        assertThrows(FormulaSyntaxException.class, () -> t.translate("abc{rank}"));
        assertThrows(FormulaSyntaxException.class, () -> t.translate("{rank}{roster_size}"));
        assertThrows(FormulaSyntaxException.class, () -> t.translate("{rank}中文"));
    }

    @Test
    void allowsLegalVariableNeighbors() {
        //运算符/空格/括号/逗号/感叹号相邻均合法
        assertDoesNotThrow(() -> t.translate("{rank} >= 3"));
        assertDoesNotThrow(() -> t.translate("!has_event('PUNISH') && {node.g001.total} >= 90"));
        assertDoesNotThrow(() -> t.translate("sum({rank}, {roster_size})"));
        assertDoesNotThrow(() -> t.translate("({rank})"));
        assertDoesNotThrow(() -> t.translate("-{rank}"));
        //引号字符串内的花括号文本不是变量引用，粘合不误伤
        assertDoesNotThrow(() -> t.translate("has_event('x{rank}y')"));
    }

    @Test
    void stripsBracesToDottedChains() {
        assertEquals("grp.u001.total * 0.7 + grp.suzhi.total * 0.3",
                t.translate("{grp.u001.total} * 0.7 + {grp.suzhi.total} * 0.3"));
        //五段式普通值坐标去括号保持点分；带目标值属性的坐标改方括号访问指标 Map 上的扁平键
        assertEquals("grp.unit.item.i001.vn >= grp.unit.item.i001['vn.targetval']",
                t.translate("{grp.unit.item.i001.vn} >= {grp.unit.item.i001.vn.targetval}"));
        //行模板普通坐标保持点分
        assertEquals("row.qty_score * row.weight", t.translate("{row.qty_score} * {row.weight}"));
    }

    @Test
    void rewritesValueAttrCoordsToFlatKeyAccess() {
        //五段式三档属性全部方括号化：扁平键 valuekey.attr 挂在指标 Map（ia）上
        assertEquals("grp.unit.item.ia['vn.targetval']",
                t.translate("{grp.unit.item.ia.vn.targetval}"));
        assertEquals("grp.unit.item.ia['vn.baseval']",
                t.translate("{grp.unit.item.ia.vn.baseval}"));
        assertEquals("grp.unit.item.ia['vn.stretchval']",
                t.translate("{grp.unit.item.ia.vn.stretchval}"));
        //行模板属性坐标同构改写
        assertEquals("row['qty.targetval']", t.translate("{row.qty.targetval}"));
        //if 门面内的属性坐标同样改写（if→三元后统一去花括号）
        assertEquals("(grp.unit.item.ia.vn == 0 ? 0 : grp.unit.item.ia['vn.targetval'])",
                t.translate("if({grp.unit.item.ia.vn} == 0, 0, {grp.unit.item.ia.vn.targetval})"));
        //回归：非属性坐标一律保持点分（组公式/票坐标/val 跨指标/参数/系数/普通五段式）
        assertEquals("grp.g005.total + ind.ia + weight.ia + val.ia.vn + param.p + sheet.coef",
                t.translate("{grp.g005.total} + {ind.ia} + {weight.ia} + {val.ia.vn} "
                        + "+ {param.p} + {sheet.coef}"));
        //尾段不在属性白名单的六段式不臆造改写（形态合法性归保存期校验闸）
        assertEquals("grp.unit.item.ia.vn.unknown",
                t.translate("{grp.unit.item.ia.vn.unknown}"));
    }

    @Test
    void rewritesIfToTernary() {
        assertEquals("(x != 0 ? 10/x : 0)",
                t.translate("if(x != 0, 10/x, 0)"));
        //输出整体裹括号，保证后续运算优先级
        assertEquals("(a ? b : c) * 2", t.translate("if(a, b, c) * 2"));
    }

    @Test
    void rewritesNestedIf() {
        String out = t.translate("if(x > 90, 100, if(x > 60, 80, 0))");
        assertEquals("(x > 90 ? 100 : (x > 60 ? 80 : 0))", out);
    }

    @Test
    void ignoresIfInsideQuotedStrings() {
        //单/双引号字符串中的 if( 原样保留
        String f = "concat('if(a,b,c)', \"if(x,y)\")";
        assertEquals(f, t.translate(f));
        //坐标 key 含 _if 不误伤（标识符边界）
        assertEquals("x_if + 1", t.translate("{x_if} + 1"));
        //elseif 不是 if
        assertEquals("elseif(a,b,c)", t.translate("elseif(a,b,c)"));
    }

    @Test
    void ifInsideFormulaWithCoords() {
        String f = "if({grp.unit.item.i001.vn} == 0, 0, {grp.unit.item.i001.out} / {grp.unit.item.i001.vn})";
        String out = t.translate(f);
        assertEquals("(grp.unit.item.i001.vn == 0 ? 0 : grp.unit.item.i001.out / grp.unit.item.i001.vn)", out);
    }

    @Test
    void validatesCaseRangeArity() {
        //n=1：4 参；n=2：6 参（11 号锚点）
        assertDoesNotThrow(() -> t.validateCaseRangeArity("case_range(x, 0, 0.9, 0.95)"));
        assertDoesNotThrow(() -> t.validateCaseRangeArity(
                "case_range({param.hc_k1}, 0, 0.9, 0.95, 1, 1)"));
        //奇数参（旧 5 参位置形态）拒绝
        FormulaSyntaxException ex = assertThrows(FormulaSyntaxException.class,
                () -> t.validateCaseRangeArity("case_range(x, 0.9, 0.95, 1, 1)"));
        assertTrue(ex.getMessage().contains("case_range 参数个数非法"));
        //少于 4 参
        assertThrows(FormulaSyntaxException.class,
                () -> t.validateCaseRangeArity("case_range(x, 1)"));
        //方括号形态（旧区间数组）括号数虽然配平但参数形态为数组字面量——元数校验先过，
        //真正拦截方括号在 Aviator 编译层（PerfExpressionEngineTest 验证）
    }

    @Test
    void caseRangeInsideStringIgnored() {
        //字符串内的 case_range( 不计数（concat 函数 F1 尚未注册，但本方法只做静态扫描不编译）
        assertDoesNotThrow(() -> t.validateCaseRangeArity("concat('case_range(a,b)', x)"));
    }

    @Test
    void unmatchedParenReported() {
        assertThrows(FormulaSyntaxException.class,
                () -> t.validateCaseRangeArity("case_range(x, 0, 0.9"));
    }
}
