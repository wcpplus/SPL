package org.farm2.perf.utils;

import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfIvalue;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 组公式静态校验（F5，E5/§3.2-B）测试。
 */
class PerfFormulaUtilsTest {

    private PerfGroup group(String id, String key, String parent) {
        PerfGroup g = new PerfGroup();
        g.setId(id);
        g.setGrpkey(key);
        g.setParentid(parent);
        return g;
    }

    private PerfEunit unit(String key) {
        PerfEunit u = new PerfEunit();
        u.setUnitkey(key);
        return u;
    }

    private PerfIvalue ivalue(String key, String type) {
        PerfIvalue v = new PerfIvalue();
        v.setValuekey(key);
        v.setValuetype(type);
        return v;
    }

    private PerfFormulaUtils.Ctx childCtx() {
        PerfFormulaUtils.Ctx ctx = new PerfFormulaUtils.Ctx();
        ctx.self = group("g1", "yeji", "root");
        ctx.childByKey.put("suzhi", group("g2", "suzhi", "root"));
        ctx.paramKeys = Set.of("coef_x");
        return ctx;
    }

    @Test
    void childEvalGroupAcceptsUnitTotalOnly() {
        //评价组 CHILD：直接下级=评分单元，仅可引 .total
        PerfFormulaUtils.Ctx ctx = new PerfFormulaUtils.Ctx();
        ctx.self = group("g1", "eval01", "root");
        ctx.unitByKey.put("u001", unit("u001"));
        PerfFormulaUtils.checkFormula("{grp.u001.total} * 0.8", PerfFormulaUtils.Scope.CHILD, ctx);
        //ind. 票内坐标在 CHILD 不允许（单元/子组汇总不引指标项）
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{ind.sales_amount} * 10", PerfFormulaUtils.Scope.CHILD, ctx));
        //非本组单元拒
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{grp.u999.total}", PerfFormulaUtils.Scope.CHILD, ctx));
    }

    private PerfFormulaUtils.Ctx itemCtx() {
        PerfFormulaUtils.Ctx ctx = new PerfFormulaUtils.Ctx();
        ctx.self = group("g1", "yeji", "root");
        ctx.unitByKey.put("u001", unit("u001"));
        ctx.unitByKey.put("u002", unit("u002"));
        ctx.valuesByIndKey.put("sales_amount",
                List.of(ivalue("value", "3"), ivalue("evidence", "1")));
        ctx.valuesByIndKey.put("grade",
                List.of(ivalue("value", "11")));
        ctx.paramKeys = Set.of("coef_x");
        return ctx;
    }

    /*------------ CHILD 场景 ------------*/

    @Test
    void childAcceptsDirectChildBuiltins() {
        PerfFormulaUtils.Ctx ctx = childCtx();
        String out = PerfFormulaUtils.checkFormula(
                "{grp.suzhi.total} * 0.3 + {sheet.coef}", PerfFormulaUtils.Scope.CHILD, ctx);
        assertTrue(out.contains("{grp.suzhi.total}"));
        //maxscore/initscore 均可
        PerfFormulaUtils.checkFormula("{grp.suzhi.maxscore} + {grp.suzhi.initscore}",
                PerfFormulaUtils.Scope.CHILD, ctx);
    }

    @Test
    void childRejectsGrandChildAndSelf() {
        PerfFormulaUtils.Ctx ctx = childCtx();
        //跨层（孙子组 key 不在直接孩子集）
        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{grp.sunzu.total}", PerfFormulaUtils.Scope.CHILD, ctx));
        assertTrue(ex.getMessage().contains("直接下级"));
        //自引（本组 key）
        RuntimeException ex2 = assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{grp.yeji.total}", PerfFormulaUtils.Scope.CHILD, ctx));
        assertTrue(ex2.getMessage().contains("不能引用本组"));
        //非内置量
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{grp.suzhi.foo}", PerfFormulaUtils.Scope.CHILD, ctx));
    }

    @Test
    void undeclaredParamRejected() {
        PerfFormulaUtils.Ctx ctx = childCtx();
        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{param.unknown} * 10", PerfFormulaUtils.Scope.CHILD, ctx));
        assertTrue(ex.getMessage().contains("未声明的参数"));
        //声明过的通过
        PerfFormulaUtils.checkFormula("{param.coef_x} * 10", PerfFormulaUtils.Scope.CHILD, ctx);
    }

    @Test
    void childAcceptsWeightBuiltin() {
        //R45：CHILD 子组坐标支持 .weight（百分制配置权重）
        PerfFormulaUtils.Ctx ctx = childCtx();
        PerfFormulaUtils.checkFormula("{grp.suzhi.weight} * {grp.suzhi.total} / 100",
                PerfFormulaUtils.Scope.CHILD, ctx);
        //评价组单元坐标同样支持 .weight
        PerfFormulaUtils.Ctx evalCtx = new PerfFormulaUtils.Ctx();
        evalCtx.self = group("g1", "eval01", "root");
        evalCtx.unitByKey.put("u001", unit("u001"));
        PerfFormulaUtils.checkFormula("{grp.u001.total} * {grp.u001.weight} / 100",
                PerfFormulaUtils.Scope.CHILD, evalCtx);
        //单元坐标不支持 maxscore
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{grp.u001.maxscore}",
                        PerfFormulaUtils.Scope.CHILD, evalCtx));
    }

    /*------------ ITEM 场景 ------------*/

    @Test
    void itemAcceptsIndicatorScoreRefs() {
        //2026-10-29 澄清：指标→票不跨评价人——变量=本组挂接指标项的本票得分 {ind.indkey}
        PerfFormulaUtils.Ctx ctx = itemCtx();
        PerfFormulaUtils.checkFormula("{ind.sales_amount} * 0.6 + {ind.grade} * 0.4 + {sheet.coef}",
                PerfFormulaUtils.Scope.ITEM, ctx);
        //外部参数可用
        PerfFormulaUtils.checkFormula("{param.coef_x} * {ind.sales_amount}",
                PerfFormulaUtils.Scope.ITEM, ctx);
    }

    @Test
    void itemAcceptsWeightRootAndRejectsMisuse() {
        PerfFormulaUtils.Ctx ctx = itemCtx();
        //R45：{weight.指标key} 取挂接权重，限本组挂接
        PerfFormulaUtils.checkFormula(
                "{ind.sales_amount}*{weight.sales_amount}/100 + {ind.grade}*{weight.grade}/100",
                PerfFormulaUtils.Scope.ITEM, ctx);
        //未挂接指标的权重拒
        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{weight.not_here}", PerfFormulaUtils.Scope.ITEM, ctx));
        assertTrue(ex.getMessage().contains("未挂接"));
        //形态：weight 仅两段
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{weight.sales_amount.x}", PerfFormulaUtils.Scope.ITEM, ctx));
        //weight 根仅 ITEM 场景，CHILD 拒
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{weight.sales_amount}", PerfFormulaUtils.Scope.CHILD, ctx));
    }

    @Test
    void itemRejectsUnitDimensionAndBadRefs() {
        PerfFormulaUtils.Ctx ctx = itemCtx();
        //单元/组级坐标在票级公式中废止（跨评价人=第③步「单元/子组汇总」的变量）
        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{grp.u001.total} * 0.8", PerfFormulaUtils.Scope.ITEM, ctx));
        assertTrue(ex.getMessage().contains("不跨评价人") || ex.getMessage().contains("请用 {ind."));
        //旧文法（单元×指标×值）一并拦截
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{grp.u001.sales_amount.value}", PerfFormulaUtils.Scope.ITEM, ctx));
        //指标未挂接
        RuntimeException ex2 = assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{ind.not_here}", PerfFormulaUtils.Scope.ITEM, ctx));
        assertTrue(ex2.getMessage().contains("未挂接"));
        //形态：ind 仅两段
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{ind.sales_amount.value}", PerfFormulaUtils.Scope.ITEM, ctx));
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{ind}", PerfFormulaUtils.Scope.ITEM, ctx));
    }

    /*------------ F7-S2：val 原始值坐标（ITEM 场景） ------------*/

    @Test
    void itemAcceptsValRootForScorableSlots() {
        PerfFormulaUtils.Ctx ctx = itemCtx();
        //数字型（3）值槽：跨指标多值运算
        PerfFormulaUtils.checkFormula(
                "{val.sales_amount.value} * {val.grade.value}", PerfFormulaUtils.Scope.ITEM, ctx);
        //与 ind/weight/param/sheet 混编
        PerfFormulaUtils.checkFormula(
                "{val.sales_amount.value}*0.6 + {ind.grade}*0.4 + {sheet.coef}",
                PerfFormulaUtils.Scope.ITEM, ctx);
        //佐证值只要是数字/选项型也可引用（assist 不拦 val，拦的是值型）
        PerfFormulaUtils.Ctx assistCtx = itemCtx();
        PerfIvalue assistNum = ivalue("assist_qty", "3");
        assistNum.setIsassist("1");
        assistCtx.valuesByIndKey.put("assist_ind", List.of(assistNum));
        PerfFormulaUtils.checkFormula("{val.assist_ind.assist_qty} * 0.1",
                PerfFormulaUtils.Scope.ITEM, assistCtx);
    }

    @Test
    void itemValRejectsNonScorableAndUnknownAndBadShape() {
        PerfFormulaUtils.Ctx ctx = itemCtx();
        //文本型值槽（evidence=类型1）不能参与数值公式
        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{val.sales_amount.evidence}",
                        PerfFormulaUtils.Scope.ITEM, ctx));
        assertTrue(ex.getMessage().contains("非数值型"), "实际=" + ex.getMessage());
        //值槽不存在
        RuntimeException ex2 = assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{val.sales_amount.nope}",
                        PerfFormulaUtils.Scope.ITEM, ctx));
        assertTrue(ex2.getMessage().contains("不存在值槽"), "实际=" + ex2.getMessage());
        //指标未挂接到本组
        RuntimeException ex3 = assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{val.not_here.value}",
                        PerfFormulaUtils.Scope.ITEM, ctx));
        assertTrue(ex3.getMessage().contains("未挂接"), "实际=" + ex3.getMessage());
        //形态：必须恰好三段 val.indkey.valuekey
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{val.sales_amount}", PerfFormulaUtils.Scope.ITEM, ctx));
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{val.a.b.c}", PerfFormulaUtils.Scope.ITEM, ctx));
        //val 根仅 ITEM 场景，CHILD 拒
        RuntimeException ex4 = assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{val.sales_amount.value}",
                        PerfFormulaUtils.Scope.CHILD, ctx));
        assertTrue(ex4.getMessage().contains("仅「指标汇总到评价人」"), "实际=" + ex4.getMessage());
    }

    /*------------ F7-S2 加固：挂接覆盖公式组内存在性与环 ------------*/

    private PerfIvalue namedIvalue(String key, String type) {
        PerfIvalue v = new PerfIvalue();
        v.setValuekey(key);
        v.setName(key + "名");
        v.setValuetype(type);
        return v;
    }

    @Test
    void gitemFormulaAcceptsCrossIndicatorRefWhenExists() {
        Map<String, List<PerfIvalue>> ctx = Map.of(
                "i_a", List.of(namedIvalue("va", "3")),
                "i_b", List.of(namedIvalue("vb", "3")));
        String formula = "{grp.unit.item.i_a.va} + {grp.unit.item.i_b.vb}";
        assertNull(PerfFormulaUtils.checkGitemFormula("i_a", formula, ctx));
    }

    @Test
    void gitemFormulaRejectsCrossIndicatorNonScorableValueAndAttr() {
        Map<String, List<PerfIvalue>> ctx = Map.of(
                "i_a", List.of(namedIvalue("va", "3")),
                "i_b", List.of(namedIvalue("vb", "1"), namedIvalue("grade", "11")));
        String textRef = "{grp.unit.item.i_a.va} + {grp.unit.item.i_b.vb}";
        String err1 = PerfFormulaUtils.checkGitemFormula("i_a", textRef, ctx);
        assertNotNull(err1);
        assertTrue(err1.contains("i_b") && err1.contains("vb名") && err1.contains("非数值型"),
                "实际=" + err1);
        //跨指标第六段属性同样要校值型，不能因 base 只校本指标而漏过
        String badAttr = "{grp.unit.item.i_b.grade.targetval}";
        String err2 = PerfFormulaUtils.checkGitemFormula("i_a", badAttr, ctx);
        assertNotNull(err2);
        assertTrue(err2.contains("目标值/单位属性只能挂数字型值"), "实际=" + err2);
    }

    @Test
    void scoreFormulaRejectsAssistValueForOwnAndCrossIndicator() {
        PerfIvalue ownValue = namedIvalue("va", "3");
        PerfIvalue ownAssist = namedIvalue("aux", "3");
        ownAssist.setIsassist("1");
        PerfIvalue peerAssist = namedIvalue("peer_aux", "3");
        peerAssist.setIsassist("1");
        Map<String, List<PerfIvalue>> ctx = Map.of(
                "i_a", List.of(ownValue, ownAssist),
                "i_b", List.of(peerAssist));

        String ownErr = PerfFormulaUtils.checkGitemFormula("i_a",
                "{grp.unit.item.i_a.va} + {grp.unit.item.i_a.aux}", ctx);
        assertNotNull(ownErr);
        assertTrue(ownErr.contains("佐证值"), "实际=" + ownErr);

        String crossErr = PerfFormulaUtils.checkGitemFormula("i_a",
                "{grp.unit.item.i_a.va} + {grp.unit.item.i_b.peer_aux}", ctx);
        assertNotNull(crossErr);
        assertTrue(crossErr.contains("佐证值") && crossErr.contains("i_b"), "实际=" + crossErr);
    }

    @Test
    void groupCrossRefsRequireExistingIndicatorAndValueSlot() {
        Map<String, List<PerfIvalue>> ctx = Map.of(
                "i_a", List.of(namedIvalue("va", "3")),
                "i_b", List.of(namedIvalue("vb", "3")));
        String badValue = PerfFormulaUtils.checkGroupCrossScoreValueRefs("i_a",
                "{grp.unit.item.i_b.typo}", ctx);
        assertNotNull(badValue);
        assertTrue(badValue.contains("不存在值槽"), "实际=" + badValue);

        String badInd = PerfFormulaUtils.checkGroupCrossScoreValueRefs("i_a",
                "{grp.unit.item.i_gone.vb}", ctx);
        assertNotNull(badInd);
        assertTrue(badInd.contains("不存在的指标"), "实际=" + badInd);
    }

    @Test
    void gitemFormulaRejectsUnknownIndicatorAndUnknownValueKey() {
        Map<String, List<PerfIvalue>> ctx = Map.of(
                "i_a", List.of(namedIvalue("va", "3")),
                "i_b", List.of(namedIvalue("vb", "3")));
        //引用同组不存在的指标
        String badInd = "{grp.unit.item.i_x.va}";
        String err1 = PerfFormulaUtils.checkGitemFormula("i_a", badInd, ctx);
        assertNotNull(err1);
        assertTrue(err1.contains("不存在的指标"), "实际=" + err1);
        //指标存在但值槽不存在
        String badVal = "{grp.unit.item.i_b.nope}";
        String err2 = PerfFormulaUtils.checkGitemFormula("i_a", badVal, ctx);
        assertNotNull(err2);
        assertTrue(err2.contains("不存在值槽"), "实际=" + err2);
    }

    @Test
    void gitemCycleDetectsMultiNodeLoopAndToleratesExternalRef() {
        //A→B、B→A：多节点环
        List<PerfFormulaUtils.GitemFormula> cyclic = List.of(
                new PerfFormulaUtils.GitemFormula("i_a", "{grp.unit.item.i_b.vb}"),
                new PerfFormulaUtils.GitemFormula("i_b", "{grp.unit.item.i_a.va}"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> PerfFormulaUtils.checkGitemCycle(cyclic));
        assertTrue(ex.getMessage().contains("循环引用"), "实际=" + ex.getMessage());

        //无环 + 引用组外指标（不在 formulas 内）不报错
        List<PerfFormulaUtils.GitemFormula> acyclic = List.of(
                new PerfFormulaUtils.GitemFormula("i_a", "{grp.unit.item.i_b.vb}"),
                new PerfFormulaUtils.GitemFormula("i_b", "{grp.unit.item.i_external.vx}"));
        assertDoesNotThrow(() -> PerfFormulaUtils.checkGitemCycle(acyclic));
    }

    @Test
    void gitemCycleToleratesSelfReference() {
        //自引=用本指标自己的值槽（原始输入）算本指标得分，R23 合法形态，不构成得分依赖环
        List<PerfFormulaUtils.GitemFormula> self = List.of(
                new PerfFormulaUtils.GitemFormula("i_a", "{grp.unit.item.i_a.va}"));
        assertDoesNotThrow(() -> PerfFormulaUtils.checkGitemCycle(self));

        //大小写不一致的自引同样放行（与 checkIndicatorFormula 的 equalsIgnoreCase 同尺）
        List<PerfFormulaUtils.GitemFormula> selfUpper = List.of(
                new PerfFormulaUtils.GitemFormula("i_a", "{grp.unit.item.I_A.va}"));
        assertDoesNotThrow(() -> PerfFormulaUtils.checkGitemCycle(selfUpper));

        //混合场景：i_a 自引+引用 i_b，i_b 无外引——无环，全放行
        List<PerfFormulaUtils.GitemFormula> mixedAcyclic = List.of(
                new PerfFormulaUtils.GitemFormula("i_a",
                        "{grp.unit.item.i_a.va} * {grp.unit.item.i_b.vb} / 100"),
                new PerfFormulaUtils.GitemFormula("i_b", "{grp.unit.item.i_b.vb}"));
        assertDoesNotThrow(() -> PerfFormulaUtils.checkGitemCycle(mixedAcyclic));

        //自引不掩盖真正的跨指标环：i_b↔i_c 仍硬拦，i_a 自引不参与成环
        List<PerfFormulaUtils.GitemFormula> mixedCyclic = List.of(
                new PerfFormulaUtils.GitemFormula("i_a", "{grp.unit.item.i_a.va}"),
                new PerfFormulaUtils.GitemFormula("i_b", "{grp.unit.item.i_c.vc}"),
                new PerfFormulaUtils.GitemFormula("i_c", "{grp.unit.item.i_b.vb}"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> PerfFormulaUtils.checkGitemCycle(mixedCyclic));
        assertTrue(ex.getMessage().contains("循环引用"), "实际=" + ex.getMessage());
    }

    /*------------ 文法 ------------*/

    @Test
    void grammarGuards() {
        PerfFormulaUtils.Ctx ctx = childCtx();
        //空公式
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("  ", PerfFormulaUtils.Scope.CHILD, ctx));
        //括号不配对
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("sum({grp.suzhi.total}", PerfFormulaUtils.Scope.CHILD, ctx));
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{grp.suzhi.total})", PerfFormulaUtils.Scope.CHILD, ctx));
        //未注册函数
        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("evil({grp.suzhi.total})", PerfFormulaUtils.Scope.CHILD, ctx));
        assertTrue(ex.getMessage().contains("未注册函数"));
        //注册函数通过（if）
        PerfFormulaUtils.checkFormula("if({grp.suzhi.total} > 0, {grp.suzhi.total}, 0)",
                PerfFormulaUtils.Scope.CHILD, ctx);
        //非法坐标前缀
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{foo.bar}", PerfFormulaUtils.Scope.CHILD, ctx));
        //结构兜底（2026-10-29 审查修复 L3）：大写变量/含空格变量/未闭合花括号/大写函数，不再静默放行
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{FOO} + 1", PerfFormulaUtils.Scope.CHILD, ctx));
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{a b} + 1", PerfFormulaUtils.Scope.CHILD, ctx));
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{grp.suzhi.total + 1", PerfFormulaUtils.Scope.CHILD, ctx));
        RuntimeException ex2 = assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("SUM({grp.suzhi.total})", PerfFormulaUtils.Scope.CHILD, ctx));
        assertTrue(ex2.getMessage().contains("蛇形小写"));
        //超长
        String huge = "x".repeat(2049);
        assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula(huge, PerfFormulaUtils.Scope.CHILD, ctx));
    }

    @Test
    void paramKeyCollectionSkipsBrokenJson() {
        //Arrays.asList 允许 null（List.of 不允许）
        List<String> keys = PerfFormulaUtils.collectParamKeys(java.util.Arrays.asList(
                "[{\"key\":\"a\"},{\"key\":\"b\"}]", "broken", null, ""));
        assertEquals(2, keys.size());
        assertTrue(keys.contains("a") && keys.contains("b"));
    }

    /*------------ L6：指标 SCOREFORMULA 函数白名单闸 ------------*/

    @Test
    void indicatorFormulaRejectsUnknownFunction() {
        List<PerfIvalue> values = List.of(ivalue("value", "3"));
        //拼错函数名：Aviator 编译期不校未注册函数，白名单是唯一拦截闸
        String err = PerfFormulaUtils.checkIndicatorFormula(
                "snm({grp.unit.item.i_x.value})", "i_x", values);
        assertTrue(err != null && err.contains("不支持的函数") && err.contains("snm"),
                "实际=" + err);
        //事件函数只属于分档树/组公式，指标得分公式禁用
        String err2 = PerfFormulaUtils.checkIndicatorFormula(
                "if(has_event('PUNISH'),0,{grp.unit.item.i_x.value})", "i_x", values);
        assertTrue(err2 != null && err2.contains("has_event"), "实际=" + err2);
    }

    @Test
    void indicatorFormulaAcceptsWhitelistedFunctions() {
        List<PerfIvalue> values = List.of(ivalue("value", "3"));
        //白名单函数（含 if 门面/case_range）保存期通过；存在性由引擎期/DAG 负责
        assertNull(PerfFormulaUtils.checkIndicatorFormula(
                "case_range({grp.unit.item.i_x.value}, 0, 60, 0, 100, 1)", "i_x", values));
        assertNull(PerfFormulaUtils.checkIndicatorFormula(
                "if({grp.unit.item.i_x.value} > 0, {grp.unit.item.i_x.value}, 0)", "i_x", values));
    }

    @Test
    void scoreFormulaRejectsBareGrpPropertyChainsOutsideBraces() {
        List<PerfIvalue> values = List.of(namedIvalue("value", "3"), namedIvalue("note", "1"));
        String dot = "{grp.unit.item.i_x.value} + grp.unit.item.i_x.note";
        String err1 = PerfFormulaUtils.checkIndicatorFormula(dot, "i_x", values);
        assertNotNull(err1);
        assertTrue(err1.contains("花括号外"), "实际=" + err1);

        String bracket = "grp['unit']['item']['i_x']['note']";
        String err2 = PerfFormulaUtils.checkIndicatorFormula(bracket, "i_x", values);
        assertNotNull(err2);
        assertTrue(err2.contains("花括号外"), "方括号属性链也必须拦截，实际=" + err2);

        //引号里的同样文字只是字符串；合法花括号坐标整段跳过
        assertNull(PerfFormulaUtils.checkBareGrpNamespace(
                "if({grp.unit.item.i_x.value} > 0, 'grp.unit.item.i_x.note', '')"));
        assertNull(PerfFormulaUtils.checkBareGrpNamespace(
                "{grp.unit.item.i_x.value}"));
    }

    @Test
    void indicatorFormulaRejectsEveryNonScorableDirectValueType() {
        for (String type : List.of("1", "2", "4", "7")) {
            PerfIvalue note = namedIvalue("note_" + type, type);
            List<PerfIvalue> values = List.of(namedIvalue("value", "3"), note);
            String err = PerfFormulaUtils.checkIndicatorFormula(
                    "sum({grp.unit.item.i_x.value}, {grp.unit.item.i_x.note_" + type + "})",
                    "i_x", values);
            assertNotNull(err, "值型 " + type + " 必须被拦");
            assertTrue(err.contains("非数值型") && err.contains(note.getName()),
                    "值型 " + type + " 实际=" + err);
        }
        //选项单选虽不是数字，但运行期投影为档分，裸值引用合法
        assertNull(PerfFormulaUtils.checkIndicatorFormula(
                "{grp.unit.item.i_x.grade}", "i_x",
                List.of(namedIvalue("grade", "11"))));
    }

    /*------------ PARAMJSON E12（引用参数，对齐引用组 schema） ------------*/

    @Test
    void paramNormalizeHappyPath() {
        String out = PerfParamJsonUtils.normalize(
                "[{\"key\":\"pro_931\",\"prokey\":\"pro_931\",\"refprojectid\":\"p2\","
                        + "\"instaggr\":\"last\",\"missingpolicy\":\"block\"}]", Set.of());
        assertTrue(out.contains("\"key\":\"pro_931\""));
        assertTrue(out.contains("\"instaggr\":\"last\""));
        //缺省聚合/缺失归一 avg/zero（E12：skip 已取消，归一 zero；F4 grade 型除外）
        String out2 = PerfParamJsonUtils.normalize(
                "[{\"prokey\":\"pro_931\",\"refprojectid\":\"p2\"}]", Set.of());
        assertTrue(out2.contains("\"instaggr\":\"avg\""));
        assertTrue(out2.contains("\"missingpolicy\":\"zero\""));
        //空归一 null
        assertEquals(null, PerfParamJsonUtils.normalize("  ", Set.of()));
        assertEquals(null, PerfParamJsonUtils.normalize("[]", Set.of()));
    }

    @Test
    void paramRejectsBadItems() {
        //缺 prokey
        assertThrows(RuntimeException.class, () ->
                PerfParamJsonUtils.normalize("[{\"refprojectid\":\"p2\"}]", Set.of()));
        //prokey 撞保留词
        assertThrows(RuntimeException.class, () ->
                PerfParamJsonUtils.normalize("[{\"prokey\":\"total\",\"refprojectid\":\"p2\"}]", Set.of()));
        //prokey 大写非法
        assertThrows(RuntimeException.class, () ->
                PerfParamJsonUtils.normalize("[{\"prokey\":\"UPPER\",\"refprojectid\":\"p2\"}]", Set.of()));
        //缺 refprojectid
        assertThrows(RuntimeException.class, () ->
                PerfParamJsonUtils.normalize("[{\"prokey\":\"pro_931\"}]", Set.of()));
        //聚合/缺失策略非法
        assertThrows(RuntimeException.class, () ->
                PerfParamJsonUtils.normalize(
                        "[{\"prokey\":\"pro_931\",\"refprojectid\":\"p2\",\"instaggr\":\"median\"}]", Set.of()));
        assertThrows(RuntimeException.class, () ->
                PerfParamJsonUtils.normalize(
                        "[{\"prokey\":\"pro_931\",\"refprojectid\":\"p2\",\"missingpolicy\":\"xxx\"}]", Set.of()));
        //同项目重复引用
        assertThrows(RuntimeException.class, () ->
                PerfParamJsonUtils.normalize(
                        "[{\"prokey\":\"pro_931\",\"refprojectid\":\"p2\"},"
                                + "{\"prokey\":\"pro_931\",\"refprojectid\":\"p2\"}]", Set.of()));
        //跨组重名
        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                PerfParamJsonUtils.normalize(
                        "[{\"prokey\":\"pro_931\",\"refprojectid\":\"p2\"}]", Set.of("pro_931")));
        assertTrue(ex.getMessage().contains("其他评价组"));
    }

    /*------------ 纯收集子组（结构上永不出分，2026-11-05 真机拍板方案一） ------------*/

    private PerfGroup fullGroup(String id, String key, String parent, String type, String name) {
        PerfGroup g = group(id, key, parent);
        g.setGrouptype(type);
        g.setName(name);
        return g;
    }

    private PerfGitem gitem(String id, String groupId, String indid) {
        PerfGitem gi = new PerfGitem();
        gi.setId(id);
        gi.setGroupid(groupId);
        gi.setIndid(indid);
        return gi;
    }

    @Test
    void nonScorableChildRejectedByCheckFormula() {
        PerfFormulaUtils.Ctx ctx = childCtx();
        ctx.nonScorableChildNames.put("suzhi", "素质组");
        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                PerfFormulaUtils.checkFormula("{grp.suzhi.total}", PerfFormulaUtils.Scope.CHILD, ctx));
        assertTrue(ex.getMessage().contains("纯收集") && ex.getMessage().contains("素质组"),
                "实际=" + ex.getMessage());
        //未入纯收集名单的坐标不受影响
        PerfFormulaUtils.Ctx ok = childCtx();
        PerfFormulaUtils.checkFormula("{grp.suzhi.total}", PerfFormulaUtils.Scope.CHILD, ok);
    }

    @Test
    void hasScorableItemSameCaliberAsEngine() {
        Map<String, List<PerfGitem>> byGroup = Map.of(
                "g_num", List.of(gitem("gi1", "g_num", "i_num")),
                "g_txt", List.of(gitem("gi2", "g_txt", "i_txt")),
                "g_assist", List.of(gitem("gi3", "g_assist", "i_assist")));
        PerfIvalue num = ivalue("v_num", "3");
        PerfIvalue text = ivalue("v_txt", "1");
        PerfIvalue assist = ivalue("v_assist", "3");
        assist.setIsassist("1");
        PerfIvalue option = ivalue("v_opt", "11");
        Map<String, List<PerfIvalue>> byInd = Map.of(
                "i_num", List.of(num), "i_txt", List.of(text),
                "i_assist", List.of(assist, option));
        //数字非佐证=可出分
        assertTrue(PerfFormulaUtils.hasScorableItem("g_num", byGroup, byInd));
        //仅文本=纯收集
        assertFalse(PerfFormulaUtils.hasScorableItem("g_txt", byGroup, byInd));
        //数字佐证+单选非佐证：只要有一个非佐证计分值即可出分
        assertTrue(PerfFormulaUtils.hasScorableItem("g_assist", byGroup, byInd));
        //无挂接组
        assertFalse(PerfFormulaUtils.hasScorableItem("g_none", byGroup, byInd));
    }

    @Test
    void collectNonScorableChildrenSemantics() {
        PerfGroup root = fullGroup("g1", "yeji", "NONE", "1", "总分");
        PerfGroup collect = fullGroup("g2", "g_collect", "g1", "2", "合理化建议");
        PerfGroup scorable = fullGroup("g3", "g_score", "g1", "2", "业绩");
        PerfGroup emptyAggr = fullGroup("g4", "g_empty", "g1", "1", "空聚合");
        PerfGroup ref = fullGroup("g5", "g_ref", "g1", "3", "引用组");
        PerfGroup aggr = fullGroup("g6", "g_aggr", "g1", "1", "建议聚合");
        PerfGroup leaf = fullGroup("g7", "g_leaf", "g6", "2", "子建议");
        List<PerfGroup> all = List.of(root, collect, scorable, emptyAggr, ref, aggr, leaf);

        Map<String, List<PerfGitem>> byGroup = Map.of(
                "g3", List.of(gitem("gi1", "g3", "i1")),
                "g2", List.of(gitem("gi2", "g2", "i2")),
                "g7", List.of(gitem("gi3", "g7", "i3")));
        Map<String, List<PerfIvalue>> byInd = Map.of(
                "i1", List.of(ivalue("v1", "3")),
                "i2", List.of(ivalue("v2", "1")),
                "i3", List.of(ivalue("v3", "1")));

        Map<String, String> non = PerfFormulaUtils.collectNonScorableChildren(root, all,
                gid -> PerfFormulaUtils.hasScorableItem(gid, byGroup, byInd));
        //纯收集评价组入集（带名称）；整棵子树仅纯收集的聚合组入集
        assertEquals("合理化建议", non.get("g_collect"));
        assertTrue(non.containsKey("g_aggr"));
        //可出分评价组不入集
        assertFalse(non.containsKey("g_score"));
        //空聚合（子树无评价组）不入集——运行期归 FORMULA_CHILD_MISSING 缺数语义
        assertFalse(non.containsKey("g_empty"));
        //引用组孩子不判定（被引项目数据运行期才知）
        assertFalse(non.containsKey("g_ref"));
    }

    /*---------------- 三级目标值引用提取（E5 目标值覆盖校验） ----------------*/

    @Test
    void extractTargetAttrRefs_threeAttrsAndSelfOrPeer() {
        String formula = "min({grp.unit.item.zzdz.value.targetval}*100,100)"
                + "+{grp.unit.item.xkxq.value.baseval}-{grp.unit.item.lkxf.value.stretchval}";
        List<PerfFormulaUtils.TargetAttrRef> refs = PerfFormulaUtils.extractTargetAttrRefs(formula);
        assertEquals(3, refs.size());
        assertTrue(refs.contains(new PerfFormulaUtils.TargetAttrRef("zzdz", "value", "targetval")));
        assertTrue(refs.contains(new PerfFormulaUtils.TargetAttrRef("xkxq", "value", "baseval")));
        assertTrue(refs.contains(new PerfFormulaUtils.TargetAttrRef("lkxf", "value", "stretchval")));
    }

    @Test
    void extractTargetAttrRefs_bareValueAndUnitIgnored() {
        //裸值坐标（无属性）与 .unit（计量单位）不属于三级目标值，不提取
        String formula = "{grp.unit.item.zzdz.value}+{grp.unit.item.zzdz.value.unit}";
        assertTrue(PerfFormulaUtils.extractTargetAttrRefs(formula).isEmpty());
    }

    @Test
    void extractTargetAttrRefs_blankAndDuplicate() {
        assertTrue(PerfFormulaUtils.extractTargetAttrRefs(null).isEmpty());
        assertTrue(PerfFormulaUtils.extractTargetAttrRefs("  ").isEmpty());
        //同一坐标重复出现只保留一条
        String dup = "{grp.unit.item.zzdz.value.targetval}+{grp.unit.item.zzdz.value.targetval}";
        List<PerfFormulaUtils.TargetAttrRef> refs = PerfFormulaUtils.extractTargetAttrRefs(dup);
        assertEquals(1, refs.size());
        assertEquals(new PerfFormulaUtils.TargetAttrRef("zzdz", "value", "targetval"), refs.get(0));
    }
}
