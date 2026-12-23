package org.farm2.perf.engine;

import org.farm2.perf.engine.expr.PerfFormulaTracer;
import org.farm2.perf.engine.model.CalcTrace;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R47 算分留痕黄金测试：选项映射/票分算式/公式实例化/系数与钳制步骤/取整步骤/开关。
 *
 * @author farm2-perf
 */
class PerfScoreEngineTraceTest {

    private final PerfScoreEngine engine = new PerfScoreEngine();

    private Scheme.ValueDef num(String key, String name) {
        Scheme.ValueDef v = new Scheme.ValueDef();
        v.setValuekey(key);
        v.setName(name);
        v.setValuetype("3");
        v.setScale(2);
        return v;
    }

    private Scheme.ValueDef opt(String key, String name, String label, String value, String score) {
        Scheme.ValueDef v = new Scheme.ValueDef();
        v.setValuekey(key);
        v.setName(name);
        v.setValuetype("11");
        Scheme.OptionDef o = new Scheme.OptionDef();
        o.setLabel(label);
        o.setValue(value);
        o.setScore(new BigDecimal(score));
        v.setOptions(List.of(o));
        return v;
    }

    private Scheme.Gitem gitem(String id, String gid, String indkey, String name,
                               BigDecimal weight, List<Scheme.ValueDef> values) {
        Scheme.Gitem g = new Scheme.Gitem();
        g.setId(id);
        g.setGroupId(gid);
        g.setIndkey(indkey);
        g.setIndname(name);
        g.setWeight(weight);
        g.setDynamicadd("0");
        g.setValues(values);
        Scheme.Indicator ind = new Scheme.Indicator();
        ind.setIndid("ind_" + id);
        ind.setIndkey(indkey);
        g.setIndicator(ind);
        return g;
    }

    private Scheme.Unit unit(String id, String gid, String key, BigDecimal weight,
                             String unitaggr, String itemagg) {
        Scheme.Unit u = new Scheme.Unit();
        u.setId(id);
        u.setGroupId(gid);
        u.setUnitkey(key);
        u.setName(key);
        u.setWeight(weight);
        u.setUnitaggr(unitaggr);
        u.setItemagg(itemagg);
        u.setSkipped(false);
        return u;
    }

    private Scheme.Group evalGroup(String id, String key, String parentId, BigDecimal weight,
                                   String childaggr) {
        Scheme.Group g = new Scheme.Group();
        g.setId(id);
        g.setGrpkey(key);
        g.setName(key);
        g.setGrouptype("2");
        g.setParentId(parentId);
        g.setWeight(weight);
        g.setChildaggr(childaggr);
        return g;
    }

    private Scheme.Group rootGroup(String id, String childaggr) {
        Scheme.Group g = new Scheme.Group();
        g.setId(id);
        g.setGrpkey("g001");
        g.setName("总分");
        g.setGrouptype("1");
        g.setParentId(null);
        g.setChildaggr(childaggr);
        return g;
    }

    private RawTicket ticket(String gid, String uid, RawTicket.RawItem... items) {
        RawTicket t = new RawTicket();
        t.setGroupId(gid);
        t.setUnitId(uid);
        t.setItems(List.of(items));
        return t;
    }

    private RawTicket.RawItem item(String gid, String indkey, Object... kv) {
        RawTicket.RawItem it = new RawTicket.RawItem();
        it.setGitemId(gid);
        it.setIndkey(indkey);
        java.util.Map<String, Object> vals = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            vals.put((String) kv[i], kv[i + 1]);
        }
        RawTicket.RawRow row = new RawTicket.RawRow();
        row.setDynId("NONE");
        row.setValues(vals);
        it.setRows(List.of(row));
        return it;
    }

    private EngineInput input(Scheme scheme, RawTicket... tickets) {
        EngineInput in = new EngineInput();
        in.setScheme(scheme);
        EngineInput.Person p = new EngineInput.Person();
        p.setObjkey("u1");
        p.setCoef(BigDecimal.ONE);
        in.setPerson(p);
        in.setParamValues(java.util.Map.of());
        TicketNormalizer.Result nr = new TicketNormalizer(scheme, java.util.Map.of())
                .normalize(List.of(tickets));
        in.setVotes(nr.votes());
        in.setDroppedTickets(nr.dropped());
        in.setEvents(List.of());
        in.setTraceEnabled(true);
        return in;
    }

    private Optional<CalcTrace> find(EngineOutput out, String stage, String unitId, Integer seq,
                                     String gitemId, String groupId) {
        return out.getTraces().stream()
                .filter(t -> stage.equals(t.getStage())
                        && (unitId == null || unitId.equals(t.getUnitId()))
                        && (seq == null || seq.equals(t.getSeq()))
                        && (gitemId == null || gitemId.equals(t.getGitemId()))
                        && (groupId == null || groupId.equals(t.getGroupId())))
                .findFirst();
    }

    @Test
    void fullChainTracesOptionMapTicketUnitAndFormulaBinding() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "formula");
        root.setFormula("{grp.g_okr.total}*{grp.g_okr.weight}/100");
        Scheme.Group eg = evalGroup("g_okr", "g_okr", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_okr", "u001", new BigDecimal("100"), "avg", "weighted_sum");
        Scheme.Gitem g1 = gitem("gi1", "g_okr", "i_k1", "评级", new BigDecimal("60"),
                List.of(opt("grade", "评级", "优", "opt_a", "95")));
        Scheme.Gitem g2 = gitem("gi2", "g_okr", "i_k2", "完成度", new BigDecimal("40"),
                List.of(num("value", "完成度")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(g1, g2));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi1", "i_k1", "grade", "opt_a"),
                        item("gi2", "i_k2", "value", new BigDecimal("80")))));

        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("89.0000")),
                "95*.6+80*.4=89；实际=" + out.getTotalScore());
        assertNotNull(out.getTraces());

        //指标项：选项→档分映射留痕
        CalcTrace itemTrace = find(out, "item", "u1", 0, "gi1", null).orElseThrow();
        assertEquals("option_map", itemTrace.getMechanism());
        assertTrue(itemTrace.getNotes().stream().anyMatch(n -> n.contains("映射档分 95")),
                itemTrace.getNotes().toString());
        assertEquals(0, new BigDecimal("95").compareTo(itemTrace.getMembers().get(0).getValue()));

        //票分：加权算式的分母逐项展开，与原始公式的 {weight}+{weight} 一一对应
        CalcTrace ticketTrace = find(out, "ticket", "u1", 0, null, null).orElseThrow();
        assertEquals("weighted_sum", ticketTrace.getMechanism());
        assertTrue(ticketTrace.getExpression().contains("÷ (60+40)"), ticketTrace.getExpression());
        assertEquals(2, ticketTrace.getMembers().size());
        assertEquals("({ind.i_k1}×{weight.i_k1} + {ind.i_k2}×{weight.i_k2}) "
                + "÷ ({weight.i_k1}+{weight.i_k2})", ticketTrace.getFormulaTemplate());

        //单元：算术平均算式；原始公式=样本数学定义式（票无公式变量根）
        CalcTrace unitTrace = find(out, "unit", "u1", null, null, null).orElseThrow();
        assertTrue(unitTrace.getExpression().contains("÷ 1"));
        assertEquals("(样本 1) ÷ 1", unitTrace.getFormulaTemplate());

        //根组：公式实例化，花括号全部换成实际值
        CalcTrace rootTrace = find(out, "group", null, null, null, "g_root").orElseThrow();
        assertEquals("formula", rootTrace.getMechanism());
        //父组公式消费的是子组已定稿的 4 位分，实例化串如实显示 89.0000
        assertEquals("89.0000*100/100", rootTrace.getFormulaBound());
        assertFalse(rootTrace.getFormulaBound().contains("{"));
        assertEquals(0, new BigDecimal("89.0000").compareTo(rootTrace.getScore()));
    }

    @Test
    void coefAndClampStepsRecordedOnRootTrace() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        root.setMaxscore(new BigDecimal("100"));
        Scheme.Group eg = evalGroup("g_okr", "g_okr", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_okr", "u001", new BigDecimal("100"), "avg", "weighted_sum");
        Scheme.Gitem g1 = gitem("gi1", "g_okr", "i_k1", "完成度", new BigDecimal("100"),
                List.of(num("value", "完成度")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(g1));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineInput in = input(s, ticket("g_okr", "u1",
                item("gi1", "i_k1", "value", new BigDecimal("95"))));
        in.getPerson().setCoef(new BigDecimal("1.2"));
        EngineOutput out = engine.evaluate(in);

        //95×1.2=114 → 钳到上限 100
        assertEquals(0, new BigDecimal("100.0000").compareTo(out.getTotalScore()));
        CalcTrace rootTrace = find(out, "group", null, null, null, "g_root").orElseThrow();
        //加权原始公式：组坐标 {grp.x.total}/{grp.x.weight}
        assertEquals("({grp.g_okr.total}×{grp.g_okr.weight}) ÷ ({grp.g_okr.weight})",
                rootTrace.getFormulaTemplate());
        List<String> acts = rootTrace.getSteps().stream().map(CalcTrace.Step::getAct).toList();
        assertTrue(acts.contains("coef"), acts.toString());
        assertTrue(acts.contains("clamp_max"), acts.toString());
        //钳制步骤前后值 114 → 100
        CalcTrace.Step clamp = rootTrace.getSteps().stream()
                .filter(st -> "clamp_max".equals(st.getAct())).findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("114.0000").compareTo(clamp.getBefore()));
        assertEquals(0, new BigDecimal("100").compareTo(clamp.getAfter()));
    }

    @Test
    void roundingStepRecordedWhenLongDecimal() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_okr", "g_okr", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_okr", "u001", new BigDecimal("100"), "avg", "weighted_sum");
        Scheme.Gitem g1 = gitem("gi1", "g_okr", "i_k1", "完成度", new BigDecimal("100"),
                List.of(num("value", "完成度")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(g1));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1", item("gi1", "i_k1", "value", new BigDecimal("80"))),
                ticket("g_okr", "u1", item("gi1", "i_k1", "value", new BigDecimal("81"))),
                ticket("g_okr", "u1", item("gi1", "i_k1", "value", new BigDecimal("83")))));

        //(80+81+83)/3 = 81.3333...
        CalcTrace unitTrace = find(out, "unit", "u1", null, null, null).orElseThrow();
        CalcTrace.Step round = unitTrace.getSteps().stream()
                .filter(st -> "round".equals(st.getAct())).findFirst().orElseThrow();
        assertTrue(round.getText().contains("81.3333"), round.getText());
    }

    @Test
    void ticketFormulaBoundWithActualValues() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_okr", "g_okr", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_okr", "u001", new BigDecimal("100"), "avg", "formula");
        u.setFormulaItem("{ind.i_k1}*{weight.i_k1}/100+{ind.i_k2}*{weight.i_k2}/100");
        Scheme.Gitem g1 = gitem("gi1", "g_okr", "i_k1", "K1", new BigDecimal("60"),
                List.of(num("value", "v1")));
        Scheme.Gitem g2 = gitem("gi2", "g_okr", "i_k2", "K2", new BigDecimal("40"),
                List.of(num("value", "v2")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(g1, g2));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi1", "i_k1", "value", new BigDecimal("90")),
                        item("gi2", "i_k2", "value", new BigDecimal("80")))));

        CalcTrace ticketTrace = find(out, "ticket", "u1", 0, null, null).orElseThrow();
        assertEquals("formula", ticketTrace.getMechanism());
        assertEquals("90*60/100+80*40/100", ticketTrace.getFormulaBound());
        assertFalse(ticketTrace.getFormulaBound().contains("{"));
        //公式机制走 formula/formulaBound 对照，不产模板
        assertNull(ticketTrace.getFormulaTemplate());
    }

    @Test
    void rowExprTrace_everyLineGetsFormulaBoundWithoutBraces() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_okr", "g_okr", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_okr", "u001", new BigDecimal("100"), "avg", "weighted_sum");
        Scheme.Gitem g = new Scheme.Gitem();
        g.setId("gi1");
        g.setGroupId("g_okr");
        g.setIndkey("i_w");
        g.setIndname("工作完成评价");
        g.setWeight(new BigDecimal("100"));
        g.setDynamicadd("1");
        g.setValues(List.of(num("score", "评分"), num("weight", "权重")));
        g.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\","
                + "\"tpl\":\"{row.weight}/{rows.weight.sum}*{row.score}\"}");
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(g));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        RawTicket.RawItem item = new RawTicket.RawItem();
        item.setGitemId("gi1");
        item.setIndkey("i_w");
        RawTicket.RawRow r1 = new RawTicket.RawRow();
        r1.setDynId("d1");
        r1.setValues(new LinkedHashMap<>(Map.of(
                "score", new BigDecimal("100"), "weight", new BigDecimal("20"))));
        RawTicket.RawRow r2 = new RawTicket.RawRow();
        r2.setDynId("d2");
        r2.setValues(new LinkedHashMap<>(Map.of(
                "score", new BigDecimal("100"), "weight", new BigDecimal("80"))));
        item.setRows(new ArrayList<>(List.of(r1, r2)));

        EngineOutput out = engine.evaluate(input(s, ticket("g_okr", "u1", item)));
        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());

        CalcTrace trace = find(out, "item", "u1", 0, "gi1", null).orElseThrow();
        assertEquals("row_expr", trace.getMechanism());
        assertNotNull(trace.getFormulaBound(), "动态行模板必须产出实例化公式，旧实现该字段恒为 null");
        assertFalse(trace.getFormulaBound().isBlank());
        assertFalse(trace.getFormulaBound().contains("{"),
                "实例化后不应残留花括号坐标: " + trace.getFormulaBound());
        String[] lines = trace.getFormulaBound().split("\n");
        assertEquals(2, lines.length, "每行一份实例化串，多行分行呈现");
        assertTrue(trace.getFormulaBound().contains("20/100*100"), trace.getFormulaBound());
        assertTrue(trace.getFormulaBound().contains("80/100*100"), trace.getFormulaBound());
    }

    @Test
    void rowExprTrace_missingCoordinateShowsMissingMarkerInBound() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_okr", "g_okr", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_okr", "u001", new BigDecimal("100"), "avg", "weighted_sum");
        Scheme.Gitem g = new Scheme.Gitem();
        g.setId("gi1");
        g.setGroupId("g_okr");
        g.setIndkey("i_w");
        g.setIndname("工作完成评价");
        g.setWeight(new BigDecimal("100"));
        g.setDynamicadd("1");
        g.setValues(List.of(num("score", "评分"), num("weight", "权重")));
        //引用任何行都不存在的 bonus 坐标：求值失败跳过，但实例化串仍要显式缺失标记
        g.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\",\"tpl\":\"{row.score}+{row.bonus}\"}");
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(g));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        RawTicket.RawItem item = new RawTicket.RawItem();
        item.setGitemId("gi1");
        item.setIndkey("i_w");
        RawTicket.RawRow r1 = new RawTicket.RawRow();
        r1.setDynId("d1");
        r1.setValues(new LinkedHashMap<>(Map.of(
                "score", new BigDecimal("80"), "weight", new BigDecimal("20"))));
        RawTicket.RawRow r2 = new RawTicket.RawRow();
        r2.setDynId("d2");
        r2.setValues(new LinkedHashMap<>(Map.of(
                "score", new BigDecimal("90"), "weight", new BigDecimal("80"))));
        item.setRows(new ArrayList<>(List.of(r1, r2)));

        EngineOutput out = engine.evaluate(input(s, ticket("g_okr", "u1", item)));
        CalcTrace trace = find(out, "item", "u1", 0, "gi1", null).orElseThrow();
        assertNotNull(trace.getFormulaBound());
        assertTrue(trace.getFormulaBound().contains(PerfFormulaTracer.MISSING),
                "缺失坐标应显〈未出分〉: " + trace.getFormulaBound());
        assertEquals(2, trace.getFormulaBound().split("\n").length, "求值失败的行也必须有实例化串");
    }

    @Test
    void avgAndSumTemplatesUseCoordinatesAndUnitMedianUsesDefinition() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "avg");
        Scheme.Group eg = evalGroup("g_okr", "g_okr", "g_root", new BigDecimal("100"), "sum");
        Scheme.Unit u = unit("u1", "g_okr", "u001", new BigDecimal("100"), "median", "sum");
        Scheme.Gitem g1 = gitem("gi1", "g_okr", "i_k1", "K1", new BigDecimal("60"),
                List.of(num("value", "v1")));
        Scheme.Gitem g2 = gitem("gi2", "g_okr", "i_k2", "K2", new BigDecimal("40"),
                List.of(num("value", "v2")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(g1, g2));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi1", "i_k1", "value", new BigDecimal("90")),
                        item("gi2", "i_k2", "value", new BigDecimal("80")))));

        //根组 avg：子组坐标求和 ÷ 个数
        CalcTrace rootTrace = find(out, "group", null, null, null, "g_root").orElseThrow();
        assertEquals("({grp.g_okr.total}) ÷ 1", rootTrace.getFormulaTemplate());
        //评价组 sum：票内求和模板（成员为单元坐标）
        CalcTrace egTrace = find(out, "group", null, null, null, "g_okr").orElseThrow();
        assertEquals("{grp.u001.total}", egTrace.getFormulaTemplate());
        //单元 median：数学定义式（样本无坐标变量）
        CalcTrace unitTrace = find(out, "unit", "u1", null, null, null).orElseThrow();
        assertTrue(unitTrace.getFormulaTemplate().contains("中位数"), unitTrace.getFormulaTemplate());
        //票 sum：{ind} 坐标相加
        CalcTrace ticketTrace = find(out, "ticket", "u1", 0, null, null).orElseThrow();
        assertEquals("{ind.i_k1} + {ind.i_k2}", ticketTrace.getFormulaTemplate());
    }

    @Test
    void tracesAbsentWhenSwitchOff() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_okr", "g_okr", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_okr", "u001", new BigDecimal("100"), "avg", "weighted_sum");
        Scheme.Gitem g1 = gitem("gi1", "g_okr", "i_k1", "完成度", new BigDecimal("100"),
                List.of(num("value", "完成度")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(g1));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineInput in = input(s, ticket("g_okr", "u1",
                item("gi1", "i_k1", "value", new BigDecimal("90"))));
        in.setTraceEnabled(false);
        EngineOutput out = engine.evaluate(in);
        assertNull(out.getTraces());
    }
}
