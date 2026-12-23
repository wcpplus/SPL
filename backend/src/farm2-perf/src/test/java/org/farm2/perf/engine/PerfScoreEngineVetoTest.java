package org.farm2.perf.engine;

import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F3 ⑦VETO 黄金值（P3 §十/§15 切片验收：04 setto(0)、17 多规则 add、03 双线 cap +10/−3→+2）。
 * 手算期望，禁止实现产出即期望；全部走 PerfScoreEngine 全链（TicketNormalizer 规范化票）。
 *
 * @author farm2-perf
 */
class PerfScoreEngineVetoTest {

    private final PerfScoreEngine engine = new PerfScoreEngine();

    /*--------------------------------- 夹具 ---------------------------------*/

    private Scheme.ValueDef num(String key, String name) {
        Scheme.ValueDef v = new Scheme.ValueDef();
        v.setValuekey(key);
        v.setName(name);
        v.setValuetype("3");
        v.setScale(2);
        return v;
    }

    /** 选项型值（label/value/score 三元组行） */
    private Scheme.ValueDef opt(String key, String name, String[][] options) {
        Scheme.ValueDef v = new Scheme.ValueDef();
        v.setValuekey(key);
        v.setName(name);
        v.setValuetype("11");
        v.setScale(2);
        java.util.List<Scheme.OptionDef> defs = new java.util.ArrayList<>();
        for (String[] o : options) {
            Scheme.OptionDef d = new Scheme.OptionDef();
            d.setLabel(o[0]);
            d.setValue(o[1]);
            d.setScore(new BigDecimal(o[2]));
            defs.add(d);
        }
        v.setOptions(defs);
        return v;
    }

    private Scheme.Gitem gitem(String id, String gid, String indkey, String name,
                               BigDecimal weight, Integer sortcode, List<Scheme.ValueDef> values) {
        Scheme.Gitem g = new Scheme.Gitem();
        g.setId(id);
        g.setGroupId(gid);
        g.setIndkey(indkey);
        g.setIndname(name);
        g.setWeight(weight);
        g.setSortcode(sortcode);
        g.setDynamicadd("0");
        g.setValues(values);
        Scheme.Indicator ind = new Scheme.Indicator();
        ind.setIndid("ind_" + id);
        ind.setIndkey(indkey);
        g.setIndicator(ind);
        return g;
    }

    /** VETOJSON 组装（对齐前端 buildVetojson 形态） */
    private String vetoOption(String valueKey, String optValue, String scopeId, String op, String value, boolean review) {
        String action = review ? "" : ",\"action\":{\"scope\":\"" + scopeId + "\",\"op\":\"" + op
                + "\",\"value\":" + value + "}";
        return "{\"trigger\":{\"type\":\"option\",\"valueKey\":\"" + valueKey
                + "\",\"optValue\":\"" + optValue + "\"}" + action + ",\"review\":" + review + "}";
    }

    private String vetoNumber(String valueKey, String min, String max, String scopeId, String op, String value) {
        String range = "";
        if (min != null) {
            range += ",\"min\":" + min;
        }
        if (max != null) {
            range += ",\"max\":" + max;
        }
        return "{\"trigger\":{\"type\":\"number\",\"valueKey\":\"" + valueKey + "\"" + range
                + "},\"action\":{\"scope\":\"" + scopeId + "\",\"op\":\"" + op
                + "\",\"value\":" + value + "},\"review\":false}";
    }

    private Scheme.Unit unit(String id, String gid, String key, BigDecimal weight, String aggr) {
        Scheme.Unit u = new Scheme.Unit();
        u.setId(id);
        u.setGroupId(gid);
        u.setUnitkey(key);
        u.setName(key);
        u.setWeight(weight);
        u.setUnitaggr(aggr);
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
        //P4-F0：票内汇总在评分单元上（默认 weighted_sum）
        return g;
    }

    private Scheme.Group rootGroup(String id) {
        Scheme.Group g = new Scheme.Group();
        g.setId(id);
        g.setGrpkey("g001");
        g.setName("总分");
        g.setGrouptype("1");
        g.setParentId(null);
        g.setChildaggr("weighted_sum");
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
        Map<String, Object> vals = new java.util.LinkedHashMap<>();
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
        in.setParamValues(Map.of());
        TicketNormalizer.Result nr = new TicketNormalizer(scheme, Map.of())
                .normalize(List.of(tickets));
        in.setVotes(nr.votes());
        in.setDroppedTickets(nr.dropped());
        in.setEvents(List.of());
        return in;
    }

    /**
     * 基础骨架：根组 g_root ← 评价组 g_okr（单元 u1 weight100 avg），
     * 业务指标 80 分定值 + 规则指标（weight 0 不计分，只挂触发）。
     */
    private Scheme baseScheme(Scheme.Gitem ruleGitem, BigDecimal capPlus, BigDecimal capMinus, BigDecimal maxscore) {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root");
        root.setCapPlus(capPlus);
        root.setCapMinus(capMinus);
        root.setMaxscore(maxscore);
        Scheme.Group eg = evalGroup("g_okr", "g_okr", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_okr", "u001", new BigDecimal("100"), "avg");
        Scheme.Gitem biz = gitem("gi_biz", "g_okr", "i_biz", "业务工作", new BigDecimal("100"), 1,
                List.of(num("score", "得分")));
        if (ruleGitem != null) {
            s.setGitems(List.of(biz, ruleGitem));
        } else {
            s.setGitems(List.of(biz));
        }
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        return s;
    }

    private Scheme.Gitem ruleGitem(String id, String vetojson, Integer sortcode, List<Scheme.ValueDef> values) {
        Scheme.Gitem g = gitem(id, "g_okr", "i_" + id, "规则指标", BigDecimal.ZERO, sortcode, values);
        g.setVetojson(vetojson);
        return g;
    }

    /** 80 分业务票 + 规则指标录入（option 型触发值） */
    private RawTicket.RawItem optRuleItem(String gitemId, String indkey, String valueKey, String optValue) {
        return item(gitemId, indkey, valueKey, optValue);
    }

    /**
     * R43 真机场景：setto(0) 后再 add +11、add −9（同组三规则按 sortcode 全序）→
     * 最终 2 分。flags 必须带逐步动作值（0/+11/−9），前端才能解释"否决置 0 为何还有 2 分"。
     */
    @Test
    void settoThenAddsEmitOrderedActionValues() {
        Scheme.Gitem veto = ruleGitem("gi_v",
                vetoOption("vc", "opt_no", "g_root", "setto", "0", false), 1,
                List.of(opt("vc", "师德达标", new String[][]{{"否", "opt_no", "0"}, {"是", "opt_yes", "0"}})));
        Scheme.Gitem plus = ruleGitem("gi_p",
                vetoNumber("bonus", "1", null, "g_root", "add", "11"), 2,
                List.of(num("bonus", "加分数")));
        Scheme.Gitem minus = ruleGitem("gi_m",
                vetoOption("verdict", "opt_issue", "g_root", "add", "-9", false), 3,
                List.of(opt("verdict", "核验结果",
                        new String[][]{{"发现问题", "opt_issue", "0"}, {"正常", "opt_ok", "0"}})));
        Scheme s = baseScheme(null, null, null, null);
        s.setGitems(List.of(s.getGitems().get(0), veto, plus, minus));
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("11")),
                        optRuleItem("gi_v", "i_gi_v", "vc", "opt_no"),
                        item("gi_p", "i_gi_p", "bonus", new BigDecimal("5")),
                        optRuleItem("gi_m", "i_gi_m", "verdict", "opt_issue"))));

        EngineOutput.GroupScore root = out.getGroupTotals().get("g001");
        assertEquals(0, root.getRaw().compareTo(new BigDecimal("11")));
        assertEquals(0, root.getScore().compareTo(new BigDecimal("2")), "实际=" + root.getScore());
        assertTrue(root.isSettoMarked());
        assertEquals(3, out.getVetoFlags().size());
        assertEquals("setto", out.getVetoFlags().get(0).getOp());
        assertEquals(0, out.getVetoFlags().get(0).getActionValue().compareTo(BigDecimal.ZERO));
        assertTrue(out.getVetoFlags().get(0).isVetoMark());
        assertEquals("add", out.getVetoFlags().get(1).getOp());
        assertEquals(0, out.getVetoFlags().get(1).getActionValue().compareTo(new BigDecimal("11")));
        assertEquals("add", out.getVetoFlags().get(2).getOp());
        assertEquals(0, out.getVetoFlags().get(2).getActionValue().compareTo(new BigDecimal("-9")));
    }

    /**
     * R43 下限分：组默认 minscore=0（即使 MAXSCORE 空，负穿底也钳 0）；
     * 配负数后组分允许为负（扣分业务），但不低于下限；maxscore 与 minscore 组成允许区间。
     */
    @Test
    void minScoreClampDefaultZeroAndNegativeFloor() {
        //评价组票 80，规则 add −90：
        Scheme.Gitem minus = ruleGitem("gi_m",
                vetoNumber("vn2", "1", null, "g_okr", "add", "-90"), 3,
                List.of(num("vn2", "扣分数")));
        RawTicket t = ticket("g_okr", "u1",
                item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                item("gi_m", "i_gi_m", "vn2", new BigDecimal("2")));

        //案一：默认下限 0、上限空 → −10 钳 0（下限恒钳，不再依赖 MAXSCORE）
        EngineOutput dflt = engine.evaluate(input(baseScheme(minus, null, null, null), t));
        assertEquals(0, dflt.getGroupTotals().get("g_okr").getScore().compareTo(BigDecimal.ZERO),
                "实际=" + dflt.getGroupTotals().get("g_okr").getScore());

        //案二：评价组下限 −50 → −10 高于下限，原样保留（负分组分可上传）
        Scheme sNeg = baseScheme(minus, null, null, null);
        sNeg.getGroups().stream().filter(x -> "g_okr".equals(x.getGrpkey())).findFirst()
                .orElseThrow().setMinscore(new BigDecimal("-50"));
        EngineOutput neg = engine.evaluate(input(sNeg, t));
        assertEquals(0, neg.getGroupTotals().get("g_okr").getScore().compareTo(new BigDecimal("-10")),
                "实际=" + neg.getGroupTotals().get("g_okr").getScore());

        //案三：下限 −50，但扣到 −80 → 钳 −50
        Scheme.Gitem minus80 = ruleGitem("gi_m2",
                vetoNumber("vn3", "1", null, "g_okr", "add", "-160"), 4,
                List.of(num("vn3", "重扣")));
        Scheme sDeep = baseScheme(minus80, null, null, null);
        sDeep.setGitems(java.util.List.of(sDeep.getGitems().get(0), minus80));
        sDeep.getGroups().stream().filter(x -> "g_okr".equals(x.getGrpkey())).findFirst()
                .orElseThrow().setMinscore(new BigDecimal("-50"));
        RawTicket t2 = ticket("g_okr", "u1",
                item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                item("gi_m2", "i_gi_m2", "vn3", new BigDecimal("1")));
        EngineOutput deep = engine.evaluate(input(sDeep, t2));
        assertEquals(0, deep.getGroupTotals().get("g_okr").getScore().compareTo(new BigDecimal("-50")),
                "实际=" + deep.getGroupTotals().get("g_okr").getScore());
    }

    /*--------------------------------- 黄金值 ---------------------------------*/

    /** 04 样：option 触发 setto(0) 根组 → 总分 0、vetoMark、raw 保留 80、flags 带档名 */
    @Test
    void settoZeroMarksVetoAndZeroesRoot() {
        Scheme.Gitem rule = ruleGitem("gi_v1",
                vetoOption("vc", "opt_bad", "g_root", "setto", "0", false), 2,
                List.of(opt("vc", "师德表现", new String[][]{{"不合格", "opt_bad", "0"}, {"合格", "opt_ok", "0"}})));
        Scheme s = baseScheme(rule, null, null, null);
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        optRuleItem("gi_v1", "i_gi_v1", "vc", "opt_bad"))));

        assertTrue(out.isComputable());
        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("0")), "实际=" + out.getTotalScore());
        EngineOutput.GroupScore root = out.getGroupTotals().get("g001");
        assertEquals(0, root.getRaw().compareTo(new BigDecimal("80")));
        assertEquals(0, root.getScore().compareTo(BigDecimal.ZERO));
        assertTrue(root.isVetoMark());
        assertTrue(root.isSettoMarked());
        assertEquals(1, out.getVetoFlags().size());
        EngineOutput.VetoFlag f = out.getVetoFlags().get(0);
        assertTrue(f.isVetoMark());
        assertEquals("g001", f.getScopeGrpkey());
        assertTrue(f.getTriggerDesc().contains("不合格"), "desc=" + f.getTriggerDesc());
        assertTrue(f.getTriggerDesc().contains("师德表现"), "desc=" + f.getTriggerDesc());
    }

    /** 未命中（选了另一档）→ 分不变、零 flags */
    @Test
    void optionNotHitKeepsScore() {
        Scheme.Gitem rule = ruleGitem("gi_v1",
                vetoOption("vc", "opt_bad", "g_root", "setto", "0", false), 2,
                List.of(opt("vc", "师德表现", new String[][]{{"不合格", "opt_bad", "0"}, {"合格", "opt_ok", "0"}})));
        Scheme s = baseScheme(rule, null, null, null);
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        optRuleItem("gi_v1", "i_gi_v1", "vc", "opt_ok"))));

        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("80.0000")));
        assertTrue(out.getVetoFlags().isEmpty());
        assertFalse(out.getGroupTotals().get("g001").isVetoMark());
    }

    /** 03 黄金：+10/−3 双线 cap±5 → +5−3=净+2（两规则=两 gitem，17 多规则 add 同构） */
    @Test
    void dualLineCapGoldenPlus10Minus3Cap5() {
        Scheme.Gitem plus = ruleGitem("gi_p",
                vetoNumber("vn", "1", null, "g_root", "add", "10"), 2,
                List.of(num("vn", "加分数")));
        Scheme.Gitem minus = ruleGitem("gi_m",
                vetoOption("vc", "opt_found", "g_root", "add", "-3", false), 3,
                List.of(opt("vc", "察访核验", new String[][]{{"发现问题", "opt_found", "0"}, {"未发现", "opt_none", "0"}})));
        Scheme s = baseScheme(plus, new BigDecimal("5"), new BigDecimal("5"), null);
        s.setGitems(List.of(s.getGitems().get(0), plus, minus));
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        item("gi_p", "i_gi_p", "vn", new BigDecimal("2")),
                        optRuleItem("gi_m", "i_gi_m", "vc", "opt_found"))));

        //80 +5(封顶吞5) −3 = 82
        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("82.0000")),
                "实际=" + out.getTotalScore());
        EngineOutput.GroupScore root = out.getGroupTotals().get("g001");
        assertEquals(0, root.getPlusDelta().compareTo(new BigDecimal("5")));
        assertEquals(0, root.getMinusDelta().compareTo(new BigDecimal("3")));
        assertEquals(0, root.getRaw().compareTo(new BigDecimal("80")));
        assertFalse(root.isVetoMark());
        //R43：flag 带规则原值 10 与封顶后生效值 5（账本显影截断）；−3 未触顶两值一致
        EngineOutput.VetoFlag plusF = out.getVetoFlags().stream()
                .filter(f -> "add".equals(f.getOp()) && f.getActionValue().signum() > 0).findFirst().orElseThrow();
        assertEquals(0, plusF.getActionValue().compareTo(new BigDecimal("5")));
        assertEquals(0, plusF.getActionValueRaw().compareTo(new BigDecimal("10")));
    }

    /** number 闭区间/空端不限：0.5 不触发（min=1）；边界 1 触发 */
    @Test
    void numberRangeClosedAndOpenEnds() {
        Scheme.Gitem rule = ruleGitem("gi_n",
                vetoNumber("vn", "1", null, "g_root", "add", "2"), 2,
                List.of(num("vn", "加分数")));
        Scheme s = baseScheme(rule, null, null, null);
        EngineOutput below = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        item("gi_n", "i_gi_n", "vn", new BigDecimal("0.5")))));
        assertEquals(0, below.getTotalScore().compareTo(new BigDecimal("80.0000")));

        EngineOutput edge = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        item("gi_n", "i_gi_n", "vn", new BigDecimal("1")))));
        assertEquals(0, edge.getTotalScore().compareTo(new BigDecimal("82.0000")),
                "实际=" + edge.getTotalScore());
    }

    /** 多票命中只作用一次（不按票数叠加）：两票都选中 → add −2 只扣一次 */
    @Test
    void anyVoteFiresOnceNotPerVote() {
        Scheme.Gitem rule = ruleGitem("gi_v1",
                vetoOption("vc", "opt_bad", "g_root", "add", "-2", false), 2,
                List.of(opt("vc", "核验", new String[][]{{"发现问题", "opt_bad", "0"}, {"未发现", "opt_ok", "0"}})));
        Scheme s = baseScheme(rule, null, null, null);
        Scheme.Unit u2 = unit("u2", "g_okr", "u002", new BigDecimal("0"), "avg");
        s.setUnits(List.of(s.getUnits().get(0), u2));
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        optRuleItem("gi_v1", "i_gi_v1", "vc", "opt_bad")),
                ticket("g_okr", "u2",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        optRuleItem("gi_v1", "i_gi_v1", "vc", "opt_bad"))));

        //两票各 80（u2 权重 0）→根 80；规则命中两次只扣一次 → 78
        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("78.0000")),
                "实际=" + out.getTotalScore());
        assertEquals(1, out.getVetoFlags().size());
    }

    /** 全序=sortcode：先 setto(60) 后 add+5 → 65；setto 不进累加器（plusDelta=5 不受 setto 影响） */
    @Test
    void rulesOrderSortcodeAndSettoNotInAccumulators() {
        Scheme.Gitem first = ruleGitem("gi_s1",
                vetoOption("vc", "opt_a", "g_root", "setto", "60", false), 2,
                List.of(opt("vc", "置分器", new String[][]{{"触发", "opt_a", "0"}})));
        Scheme.Gitem second = ruleGitem("gi_s2",
                vetoOption("vc2", "opt_b", "g_root", "add", "5", false), 3,
                List.of(opt("vc2", "加分器", new String[][]{{"触发", "opt_b", "0"}})));
        Scheme s = baseScheme(first, null, null, null);
        s.setGitems(List.of(s.getGitems().get(0), first, second));
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        optRuleItem("gi_s1", "i_gi_s1", "vc", "opt_a"),
                        optRuleItem("gi_s2", "i_gi_s2", "vc2", "opt_b"))));

        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("65.0000")),
                "实际=" + out.getTotalScore());
        EngineOutput.GroupScore root = out.getGroupTotals().get("g001");
        assertTrue(root.isSettoMarked());
        assertFalse(root.isVetoMark());
        assertEquals(0, root.getPlusDelta().compareTo(new BigDecimal("5")));
        assertEquals(0, root.getMinusDelta().compareTo(BigDecimal.ZERO));
    }

    /** 03 双案：根 MAXSCORE 空=add 不被吞（保留超上限）；配 100=吞到 100；负穿底配 MAXSCORE 时保 0 */
    @Test
    void maxscoreClampTwoCases() {
        Scheme.Gitem plus = ruleGitem("gi_p",
                vetoNumber("vn", "1", null, "g_root", "add", "10"), 2,
                List.of(num("vn", "加分数")));
        Scheme.Gitem minus = ruleGitem("gi_m",
                vetoNumber("vn2", "1", null, "g_root", "add", "-90"), 3,
                List.of(num("vn2", "扣分数")));
        //案一：MAXSCORE 空 → 80+10=90 原样保留
        Scheme s1 = baseScheme(plus, null, null, null);
        EngineOutput keep = engine.evaluate(input(s1,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        item("gi_p", "i_gi_p", "vn", new BigDecimal("2")))));
        assertEquals(0, keep.getTotalScore().compareTo(new BigDecimal("90.0000")),
                "实际=" + keep.getTotalScore());

        //案二：MAXSCORE=85 → 90 钳 85
        Scheme s2 = baseScheme(plus, null, null, new BigDecimal("85"));
        EngineOutput eat = engine.evaluate(input(s2,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        item("gi_p", "i_gi_p", "vn", new BigDecimal("2")))));
        assertEquals(0, eat.getTotalScore().compareTo(new BigDecimal("85.0000")),
                "实际=" + eat.getTotalScore());

        //保 0：80−90=−10，MAXSCORE=100 → 钳 [0,100] → 0
        Scheme s3 = baseScheme(minus, null, null, new BigDecimal("100"));
        EngineOutput floor = engine.evaluate(input(s3,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        item("gi_m", "i_gi_m", "vn2", new BigDecimal("2")))));
        assertEquals(0, floor.getTotalScore().compareTo(new BigDecimal("0")),
                "实际=" + floor.getTotalScore());
    }

    /** 子组修正参与父组求和：评价组层 add+5 → 根组跟着 +5 */
    @Test
    void childGroupVetoPropagatesToParent() {
        Scheme s = baseScheme(null, null, null, null);
        Scheme.Gitem rule = ruleGitem("gi_v1",
                vetoOption("vc", "opt_bad", "g_okr", "add", "5", false), 2,
                List.of(opt("vc", "核验", new String[][]{{"发现问题", "opt_bad", "0"}})));
        s.setGitems(List.of(s.getGitems().get(0), rule));
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        optRuleItem("gi_v1", "i_gi_v1", "vc", "opt_bad"))));

        //评价组 80+5=85（weight100）→ 根 85
        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("85.0000")),
                "实际=" + out.getTotalScore());
        EngineOutput.GroupScore eg = out.getGroupTotals().get("g_okr");
        assertEquals(0, eg.getScore().compareTo(new BigDecimal("85")));
        assertEquals(0, eg.getPlusDelta().compareTo(new BigDecimal("5")));
    }

    /** review=true：只产 flag 不执行 */
    @Test
    void reviewOnlyProducesFlagNoExecution() {
        Scheme.Gitem rule = ruleGitem("gi_v1",
                vetoOption("vc", "opt_bad", "g_root", "setto", "0", true), 2,
                List.of(opt("vc", "核验", new String[][]{{"发现问题", "opt_bad", "0"}})));
        Scheme s = baseScheme(rule, null, null, null);
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        optRuleItem("gi_v1", "i_gi_v1", "vc", "opt_bad"))));

        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("80.0000")));
        assertEquals(1, out.getVetoFlags().size());
        assertTrue(out.getVetoFlags().get(0).isReviewOnly());
        assertFalse(out.getVetoFlags().get(0).isVetoMark());
        assertNull(out.getVetoFlags().get(0).getScopeGrpkey());
        assertFalse(out.getGroupTotals().get("g001").isSettoMarked());
    }

    /** skipped 单元的票不触发（FAILSAFE 物化废弃后规则不殃及） */
    @Test
    void skippedUnitVotesDoNotTrigger() {
        Scheme.Gitem rule = ruleGitem("gi_v1",
                vetoOption("vc", "opt_bad", "g_root", "setto", "0", false), 2,
                List.of(opt("vc", "核验", new String[][]{{"发现问题", "opt_bad", "0"}})));
        Scheme s = baseScheme(rule, null, null, null);
        s.getUnits().get(0).setSkipped(true);
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        optRuleItem("gi_v1", "i_gi_v1", "vc", "opt_bad"))));

        //全组 skipped → NO_VOTE pending；规则也不触发（无 flag）
        assertFalse(out.isComputable());
        assertEquals("NO_VOTE", out.getPendingReason());
        assertTrue(out.getVetoFlags().isEmpty());
    }

    /** 目标组无分（pending）：命中仍显影 flag，组无分不执行 */
    @Test
    void triggerOnPendingGroupRecordsFlagOnly() {
        Scheme.Gitem rule = ruleGitem("gi_v1",
                vetoOption("vc", "opt_bad", "g_okr", "add", "5", false), 2,
                List.of(opt("vc", "核验", new String[][]{{"发现问题", "opt_bad", "0"}})));
        Scheme s = baseScheme(rule, null, null, null);
        //单元 MINRATER=2 只给 1 票 → 评价组无分
        s.getUnits().get(0).setMinrater(2);
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        optRuleItem("gi_v1", "i_gi_v1", "vc", "opt_bad"))));

        assertFalse(out.isComputable());
        assertEquals("MIN_RATER", out.getPendingReason());
        assertEquals(1, out.getVetoFlags().size(), "pending 下命中仍显影");
        assertNull(out.getGroupTotals().get("g_okr").getScore());
    }

    /** 坏 VETOJSON：warning 显影不炸算分（分数照常） */
    @Test
    void brokenVetoJsonWarnsNotThrows() {
        Scheme.Gitem rule = ruleGitem("gi_v1", "{not-json", 2,
                List.of(num("vn", "值")));
        Scheme s = baseScheme(rule, null, null, null);
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        item("gi_v1", "i_gi_v1", "vn", new BigDecimal("1")))));

        assertTrue(out.isComputable());
        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("80.0000")));
        assertTrue(out.getWarnings().stream().anyMatch(w -> "VETO_BAD_JSON".equals(w.getCode())));
    }

    /** trimmean 票数≤2n 降级 avg → warning TRIMMEAN_FALLBACK（缺值矩阵 §9 行） */
    @Test
    void trimmeanFallbackWarns() {
        Scheme s = baseScheme(null, null, null, null);
        s.getUnits().get(0).setUnitaggr("{\"fn\":\"trimmean\",\"n\":1}");
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1", item("gi_biz", "i_biz", "score", new BigDecimal("80"))),
                ticket("g_okr", "u1", item("gi_biz", "i_biz", "score", new BigDecimal("90")))));

        assertTrue(out.isComputable());
        //2 票 ≤ 2n=2 → 降级 avg=85
        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("85.0000")));
        assertNotNull(out.getWarnings().stream()
                .filter(w -> "TRIMMEAN_FALLBACK".equals(w.getCode())).findFirst().orElse(null));
    }

    /*---------------- F7-S2：共评合成票进 VETO 合并列（规则可作用父/根组） ----------------*/

    private Scheme.Group sharedGroup(String id, String key) {
        Scheme.Group g = new Scheme.Group();
        g.setId(id);
        g.setGrpkey(key);
        g.setName(key);
        g.setGrouptype("4");
        g.setParentId("g_root");
        g.setWeight(new BigDecimal("100"));
        g.setChildaggr("weighted_sum");
        return g;
    }

    private RawTicket sharedTicket(String gid, RawTicket.RawItem... items) {
        RawTicket t = new RawTicket();
        t.setGroupId(gid);
        t.setUnitId("NONE");
        t.setRaterKey("SHARED");
        t.setItems(List.of(items));
        return t;
    }

    private EngineInput sharedOnlyInput(Scheme scheme, RawTicket... shared) {
        EngineInput in = new EngineInput();
        in.setScheme(scheme);
        EngineInput.Person p = new EngineInput.Person();
        p.setObjkey("u1");
        p.setCoef(BigDecimal.ONE);
        in.setPerson(p);
        in.setParamValues(Map.of());
        in.setVotes(List.of());
        in.setSharedTickets(List.of(shared));
        in.setEvents(List.of());
        return in;
    }

    /** 共评挂接的 number 规则由合成票触发，add +5 作用到根组（所有节点 VETO 吃合并票） */
    @Test
    void sharedVoteTriggersRootAddVeto() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root");
        Scheme.Group sg = sharedGroup("g_s", "g_shared");
        Scheme.Gitem biz = gitem("gi_biz", "g_s", "i_biz", "业务", new BigDecimal("100"), 1,
                List.of(num("score", "得分")));
        //规则指标权重 0：bonus≥1 触发根组 add +5
        Scheme.Gitem rule = gitem("gi_rule", "g_s", "i_rule", "规则", BigDecimal.ZERO, 2,
                List.of(num("bonus", "加分数")));
        rule.setVetojson(vetoNumber("bonus", "1", null, "g_root", "add", "5"));
        s.setGroups(List.of(root, sg));
        s.setUnits(List.of());
        s.setGitems(List.of(biz, rule));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(sharedOnlyInput(s,
                sharedTicket("g_s",
                        item("gi_biz", "i_biz", "score", new BigDecimal("80")),
                        item("gi_rule", "i_rule", "bonus", new BigDecimal("5")))));

        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        EngineOutput.GroupScore rootScore = out.getGroupTotals().get("g001");
        //共评组 80（规则项权重 0），根组继承 80 后 VETO add +5 → 85
        assertEquals(0, new BigDecimal("85").compareTo(rootScore.getScore()),
                "实际=" + rootScore.getScore());
        assertEquals(0, new BigDecimal("5").compareTo(rootScore.getPlusDelta()));
        assertTrue(out.getVetoFlags().stream().anyMatch(f -> "add".equals(f.getOp())));
    }
}
