package org.farm2.perf.engine;

import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.golden.PerfGoldenFixture;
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
 * F2 黄金值冒烟（P3 §15.1，后续 F6a 前与用户共算扩展为 T0 完整夹具）：
 * 13 OKR 加权、00 行 expr+双单元+{sheet.coef}、11 case_range+连乘引用组。
 *
 * @author farm2-perf
 */
class PerfScoreEngineGoldenTest {

    private final PerfScoreEngine engine = new PerfScoreEngine();

    private Scheme.ValueDef num(String key, String name) {
        Scheme.ValueDef v = new Scheme.ValueDef();
        v.setValuekey(key);
        v.setName(name);
        v.setValuetype("3");
        v.setScale(2);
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
        //P4-F0：票内汇总 ITEMAGG/FORMULAITEM 已下沉到评分单元（默认 weighted_sum）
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
        return inputWith(scheme, Map.of(), tickets);
    }

    private EngineInput inputWith(Scheme scheme,
                                  java.util.Map<String, java.util.Map<String, java.util.Set<String>>> universe,
                                  RawTicket... tickets) {
        EngineInput in = new EngineInput();
        in.setScheme(scheme);
        EngineInput.Person p = new EngineInput.Person();
        p.setObjkey("u1");
        p.setCoef(BigDecimal.ONE);
        in.setPerson(p);
        in.setParamValues(Map.of());
        TicketNormalizer.Result nr = new TicketNormalizer(scheme, universe)
                .normalize(List.of(tickets));
        in.setVotes(nr.votes());
        in.setDroppedTickets(nr.dropped());
        in.setEvents(List.of());
        return in;
    }

    /**
     * 13 号最简：单评价组两指标 60/40 加权，单单元 avg（一票），根组 weighted_sum。
     * M4 起方案定义消费 PerfGoldenFixture canonical builder（§20.6/A3）；票与驱动保留本地
     * （引擎直测不经 Provider，fixture 的 tdata/实体双源塑形在此不适用），期望值 86.0000 逐位不动。
     */
    @Test
    void okrLikeWeighted() {
        Scheme s = new Scheme();
        Scheme.Group root = PerfGoldenFixture.rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = PerfGoldenFixture.evalGroup("g_okr", "g_okr", "g_root", "weighted_sum");
        Scheme.Unit u = PerfGoldenFixture.unit("u1", "g_okr", "u001");
        Scheme.Gitem g1 = PerfGoldenFixture.gitem("gi1", "g_okr", "i_k1", "0",
                List.of(PerfGoldenFixture.num("value", "完成度")));
        g1.setWeight(new BigDecimal("60"));
        g1.setIndname("K1");
        Scheme.Gitem g2 = PerfGoldenFixture.gitem("gi2", "g_okr", "i_k2", "0",
                List.of(PerfGoldenFixture.num("value", "完成度")));
        g2.setWeight(new BigDecimal("40"));
        g2.setIndname("K2");
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(g1, g2));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_okr", "u1", item("gi1", "i_k1", "value", new BigDecimal("90")),
                        item("gi2", "i_k2", "value", new BigDecimal("80")))));

        assertTrue(out.isComputable());
        //票分=90*.6+80*.4=86；单元=86；组=86；根=86
        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("86.0000")),
                "实际=" + out.getTotalScore());
    }

        /**
     * P4-echo 多源回显自动装配：自评单元（前排）与领导单元（本票）两人各一张票同批规范化。
     * 领导单元只圈"评分"，权重经 SHOWVALUEJSON 从自评票按行序号同行打底+echo 显式引用
     * （跨单元 dynitem 独立、行 ID 不同，配对只认行序号）；
     * 自评单元权重 0 不贡献组总分，组总分=领导票 87.5。
     */
    @Test
    void rowExprUsesEchoRowsFromPriorTicket() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_w", "g_w", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit self = unit("u_self", "g_w", "self", new BigDecimal("0"), "avg");
        self.setSortcode(1);
        Scheme.Unit boss = unit("u_boss", "g_w", "boss", new BigDecimal("100"), "avg");
        boss.setSortcode(2);
        boss.setShowUnits(List.of("self"));
        boss.setShowValues(java.util.Map.of("gi_w",
                new java.util.LinkedHashSet<>(List.of("weight", "score"))));
        Scheme.Gitem work = gitem("gi_w", "g_w", "i_w", "重点工作", new BigDecimal("100"),
                List.of(num("score", "得分"), num("weight", "权重")));
        work.setDynamicadd("1");
        //领导票公式：自己的评分 × 自评同行权重 / 自评票权重总和
        work.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\","
                + "\"tpl\":\"{row.score} * {echo.weight} / {echo.rows.weight.sum}\"}");
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(self, boss));
        s.setGitems(List.of(work));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        //自评票：两行（评分+权重都填）
        RawTicket.RawRow s1 = new RawTicket.RawRow();
        s1.setDynId("d1");
        s1.setValues(java.util.Map.of("score", new BigDecimal("85"), "weight", new BigDecimal("1")));
        RawTicket.RawRow s2 = new RawTicket.RawRow();
        s2.setDynId("d2");
        s2.setValues(java.util.Map.of("score", new BigDecimal("88"), "weight", new BigDecimal("3")));
        RawTicket selfTicket = ticket("g_w", "u_self", dynamicItem("gi_w", "i_w", s1, s2));
        //领导票：只录两行评分（无 weight——只圈了"评分"值）。真机形态：本单元独立 dynitem，
        //行 ID 与自评票不同，打底能否成立完全取决于行序号对齐（旧 DYNID 配对在此形状下会打成 0 分）
        RawTicket.RawRow b1 = new RawTicket.RawRow();
        b1.setDynId("b1");
        b1.setValues(java.util.Map.of("score", new BigDecimal("80")));
        RawTicket.RawRow b2 = new RawTicket.RawRow();
        b2.setDynId("b2");
        b2.setValues(java.util.Map.of("score", new BigDecimal("90")));
        RawTicket bossTicket = ticket("g_w", "u_boss", dynamicItem("gi_w", "i_w", b1, b2));

        //领导单元可评宇宙=只评 score（weight 非本单元义务）
        java.util.Map<String, java.util.Map<String, java.util.Set<String>>> universe =
                java.util.Map.of("u_boss", java.util.Map.of("gi_w", java.util.Set.of("score")));

        EngineOutput out = engine.evaluate(inputWith(s, universe, selfTicket, bossTicket));
        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        //80×1/4 + 90×3/4 = 20 + 67.5 = 87.5
        assertEquals(0, new BigDecimal("87.5").compareTo(out.getTotalScore()),
                "实际=" + out.getTotalScore());
    }

    /** P4-echo：本单元可评宇宙内的选项值缺失，即使前排回显带值也不顶替义务，仍判残票丢弃 */
    @Test
    void echoDoesNotExemptMissingOptionValue() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_w", "g_w", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit self = unit("u_self", "g_w", "self", new BigDecimal("0"), "avg");
        self.setSortcode(1);
        Scheme.Unit boss = unit("u_boss", "g_w", "boss", new BigDecimal("100"), "avg");
        boss.setSortcode(2);
        boss.setShowUnits(List.of("self"));
        boss.setShowValues(java.util.Map.of("gi_w",
                new java.util.LinkedHashSet<>(List.of("score", "grade"))));
        Scheme.ValueDef grade = new Scheme.ValueDef();
        grade.setValuekey("grade");
        grade.setName("等级");
        grade.setValuetype("11");
        Scheme.OptionDef opt = new Scheme.OptionDef();
        opt.setLabel("A");
        opt.setValue("A");
        opt.setScore(new BigDecimal("100"));
        grade.setOptions(List.of(opt));
        Scheme.Gitem work = gitem("gi_w", "g_w", "i_w", "重点工作", new BigDecimal("100"),
                List.of(num("score", "得分"), grade));
        work.setDynamicadd("1");
        work.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\",\"tpl\":\"{row.score}\"}");
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(self, boss));
        s.setGitems(List.of(work));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        //自评票：评分+等级都填
        RawTicket.RawRow s1 = new RawTicket.RawRow();
        s1.setDynId("d1");
        java.util.Map<String, Object> sv = new java.util.LinkedHashMap<>();
        sv.put("score", new BigDecimal("85"));
        sv.put("grade", "A");
        s1.setValues(sv);
        RawTicket selfTicket = ticket("g_w", "u_self", dynamicItem("gi_w", "i_w", s1));
        //领导票：可评宇宙含 grade 却没填——前排带了等级也不豁免
        RawTicket.RawRow b1 = new RawTicket.RawRow();
        b1.setDynId("d1");
        b1.setValues(java.util.Map.of("score", new BigDecimal("80")));
        RawTicket bossTicket = ticket("g_w", "u_boss", dynamicItem("gi_w", "i_w", b1));

        java.util.Map<String, java.util.Map<String, java.util.Set<String>>> universe =
                java.util.Map.of("u_boss",
                        java.util.Map.of("gi_w", new java.util.LinkedHashSet<>(List.of("score", "grade"))));

        EngineOutput out = engine.evaluate(inputWith(s, universe, selfTicket, bossTicket));
        assertFalse(out.isComputable(), "宇宙内选项值缺失不应被回显豁免");
        assertEquals("NO_VOTE", out.getPendingReason());
    }

    /**
     * P4-echo 限定源多源：自评/直属领导/副总经理三级，总经理票公式显式引用两个源
     * （self 的同行权重+权重总和、boss 的同行评分），前排两单元权重 0 不贡献组总分。
     */
    @Test
    void rowExprWithQualifiedMultiEchoSources() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_w", "g_w", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit self = unit("u_self", "g_w", "self", new BigDecimal("0"), "avg");
        self.setSortcode(1);
        Scheme.Unit boss = unit("u_boss", "g_w", "boss", new BigDecimal("0"), "avg");
        boss.setSortcode(2);
        boss.setShowUnits(List.of("self"));
        boss.setShowValues(java.util.Map.of("gi_w",
                new java.util.LinkedHashSet<>(List.of("weight", "score"))));
        Scheme.Unit gm = unit("u_gm", "g_w", "gm", new BigDecimal("100"), "avg");
        gm.setSortcode(3);
        gm.setShowUnits(List.of("self", "boss"));
        gm.setShowValues(java.util.Map.of("gi_w",
                new java.util.LinkedHashSet<>(List.of("weight", "score"))));
        Scheme.Gitem work = gitem("gi_w", "g_w", "i_w", "重点工作", new BigDecimal("100"),
                List.of(num("score", "得分"), num("weight", "权重")));
        work.setDynamicadd("1");
        //(本人评分+直属领导同行评分)/2 × 自评同行权重/自评权重总和
        work.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\",\"tpl\":\"({row.score} + {echo.boss.score}) / 2"
                + " * {echo.self.weight} / {echo.self.rows.weight.sum}\"}");
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(self, boss, gm));
        s.setGitems(List.of(work));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        RawTicket selfTicket = ticket("g_w", "u_self", dynamicItem("gi_w", "i_w",
                scoreWeightRow("85", "1"), scoreWeightRow("88", "3")));
        //直属领导票只填评分（权重由自评打底）
        RawTicket.RawRow br1 = new RawTicket.RawRow();
        br1.setDynId("b_x");
        br1.setValues(java.util.Map.of("score", new BigDecimal("82")));
        RawTicket.RawRow br2 = new RawTicket.RawRow();
        br2.setDynId("b_y");
        br2.setValues(java.util.Map.of("score", new BigDecimal("88")));
        RawTicket bossTicket = ticket("g_w", "u_boss", dynamicItem("gi_w", "i_w", br1, br2));
        //总经理票
        RawTicket.RawRow gr1 = new RawTicket.RawRow();
        gr1.setDynId("g_x");
        gr1.setValues(java.util.Map.of("score", new BigDecimal("80")));
        RawTicket.RawRow gr2 = new RawTicket.RawRow();
        gr2.setDynId("g_y");
        gr2.setValues(java.util.Map.of("score", new BigDecimal("90")));
        RawTicket gmTicket = ticket("g_w", "u_gm", dynamicItem("gi_w", "i_w", gr1, gr2));

        //自评票行固定为 d_x/d_y（helper row() 原本用身份哈希）；三张票行 ID 刻意全不同，
        //还原真机各单元独立 dynitem 形状——跨单元打底只按行序号对齐，与 ID 是否同名无关
        selfTicket.getItems().get(0).getRows().get(0).setDynId("d_x");
        selfTicket.getItems().get(0).getRows().get(1).setDynId("d_y");

        java.util.Map<String, java.util.Map<String, java.util.Set<String>>> universe =
                java.util.Map.of(
                        "u_boss", java.util.Map.of("gi_w", java.util.Set.of("score")),
                        "u_gm", java.util.Map.of("gi_w", java.util.Set.of("score")));

        EngineOutput out = engine.evaluate(inputWith(s, universe, selfTicket, bossTicket, gmTicket));
        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        //行1：(80+82)/2*1/4=20.25；行2：(90+88)/2*3/4=66.75；合计 87.0
        assertEquals(0, new BigDecimal("87.0").compareTo(out.getTotalScore()),
                "实际=" + out.getTotalScore());
    }

    /** 行间聚合变量 {rows.值key.sum}：动态权重加权平均（权重占比归一，不要求权重合计 100） */
    @Test
    void rowExprWithCrossRowAggregateWeightedAverage() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_w", "g_w", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u1 = unit("u1", "g_w", "u001", new BigDecimal("100"), "avg");
        Scheme.Gitem work = gitem("gi_w", "g_w", "i_w", "重点工作", new BigDecimal("100"),
                List.of(num("score", "得分"), num("weight", "权重")));
        work.setDynamicadd("1");
        //每行：得分×权重/总权重；行间 sum → 加权平均
        work.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\","
                + "\"tpl\":\"{row.score} * {row.weight} / {rows.weight.sum}\"}");
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u1));
        s.setGitems(List.of(work));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        //80×1/4 + 90×3/4 = 20 + 67.5 = 87.5
        RawTicket t = ticket("g_w", "u1",
                dynamicItem("gi_w", "i_w",
                        scoreWeightRow("80", "1"), scoreWeightRow("90", "3")));
        EngineOutput out = engine.evaluate(input(s, t));
        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        assertEquals(0, new BigDecimal("87.5").compareTo(out.getTotalScore()),
                "实际=" + out.getTotalScore());
    }

    /** P4-F0 下沉验证：同组两单元票内汇总各自独立（u1=avg、u2=sum），互不影响 */
    @Test
    void itemAggrIsPerUnitAfterF0Move() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u1 = unit("u1", "g_e", "u001", new BigDecimal("50"), "avg");
        u1.setItemagg("avg");
        Scheme.Unit u2 = unit("u2", "g_e", "u002", new BigDecimal("50"), "avg");
        u2.setItemagg("sum");
        Scheme.Gitem g1 = gitem("gi1", "g_e", "i_k1", "K1", new BigDecimal("50"),
                List.of(num("value", "完成度")));
        Scheme.Gitem g2 = gitem("gi2", "g_e", "i_k2", "K2", new BigDecimal("50"),
                List.of(num("value", "完成度")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u1, u2));
        s.setGitems(List.of(g1, g2));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        //u1 票：80/90 → avg=85；u2 票：60/40 → sum=100；组=50%*85+50%*100=92.5
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_e", "u1", item("gi1", "i_k1", "value", new BigDecimal("80")),
                        item("gi2", "i_k2", "value", new BigDecimal("90"))),
                ticket("g_e", "u2", item("gi1", "i_k1", "value", new BigDecimal("60")),
                        item("gi2", "i_k2", "value", new BigDecimal("40")))));
        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        assertEquals(0, new BigDecimal("92.5").compareTo(out.getTotalScore()),
                "实际=" + out.getTotalScore());
    }

    /**
     * 00 号：行 expr（评分*权重，行间 sum）+ 双单元（自评/考核者 50/50）+ 根组公式 {sheet.coef}。
     * M4 起方案定义消费 PerfGoldenFixture canonical builder（§20.6/A3）；动态票与引擎驱动保留本地
     * （引擎直测不经 Provider，fixture 的 tdata/实体双源塑形在此不适用），期望值逐位不动。
     */
    @Test
    void frontCompanyRowExprTwoUnitsAndCoef() {
        Scheme s = new Scheme();
        Scheme.Group root = PerfGoldenFixture.rootGroup("g_root", "formula");
        root.setFormula("{grp.g_work.total} * {sheet.coef}");
        Scheme.Group eg = PerfGoldenFixture.evalGroup("g_work", "g_work", "g_root", "weighted_sum");
        //两单元各 50
        Scheme.Unit self = PerfGoldenFixture.unit("u_self", "g_work", "self");
        self.setWeight(new BigDecimal("50"));
        Scheme.Unit boss = PerfGoldenFixture.unit("u_boss", "g_work", "boss");
        boss.setWeight(new BigDecimal("50"));
        //动态行指标：值=评分 qty_score、行权重 weight
        Scheme.Gitem work = PerfGoldenFixture.gitem("gi_w", "g_work", "i_work", "1",
                List.of(PerfGoldenFixture.num("qty_score", "评分"), PerfGoldenFixture.num("weight", "行权重"),
                        textVal("content", "内容")));
        work.setIndname("重点工作");
        work.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\",\"tpl\":\"{row.qty_score} * {row.weight}\"}");
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(self, boss));
        s.setGitems(List.of(work));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        //自评：两行 80*1 + 90*1 = 170；考核者：两行 85*1 + 95*1 = 180
        RawTicket selfTicket = ticket("g_work", "u_self",
                dynamicItem("gi_w", "i_work",
                        row(new BigDecimal("80"), new BigDecimal("1"), "a"),
                        row(new BigDecimal("90"), new BigDecimal("1"), "b")));
        RawTicket bossTicket = ticket("g_work", "u_boss",
                dynamicItem("gi_w", "i_work",
                        row(new BigDecimal("85"), new BigDecimal("1"), "c"),
                        row(new BigDecimal("95"), new BigDecimal("1"), "d")));

        EngineInput in = input(s, selfTicket, bossTicket);
        in.getPerson().setCoef(new BigDecimal("1.0"));
        EngineOutput out = engine.evaluate(in);

        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        //单元 self=170 boss=180；组=(170+180)/2=175；根=175*1.0
        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("175.0000")),
                "实际=" + out.getTotalScore());

        //coef=1.1
        in.getPerson().setCoef(new BigDecimal("1.1"));
        EngineOutput out2 = engine.evaluate(in);
        assertEquals(0, out2.getTotalScore().compareTo(new BigDecimal("192.5000")),
                "coef 后=" + out2.getTotalScore());
    }

    /**
     * 11 号：K1 引用组 case_range({param.x})，根组公式 K1*K2*K3（夹具给引用分）。
     * L5 限制：RefInstanceResolver 尚不存在，正式侧 CycleRuntimeDataProvider 的 paramValues/refScoresOf
     * 恒返空集（CycleRuntimeDataProvider:160-169），本案依赖 ref 分与数值参数，无法做真双源对照，
     * 保留引擎单源直注（resolvedScores/paramValues 手工喂入），勿伪装成 PerfGoldenFixture 双源案例。
     */
    @Test
    void huichuanLikeRefParamCaseRangeChain() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "formula");
        root.setFormula("{grp.k1.total} * {grp.k2.total} * {grp.k3.total}");
        //K1 引用组（直接给 resolvedScores，last=0.95），其组分=case_range 由组公式承载不了——
        //引用组分数=InstAggrs(last)=0.95；case_range 在根公式对参数做
        Scheme.Group k1 = refGroup("g_k1", "k1", "g_root");
        Scheme.Group k2 = evalGroup("g_k2", "k2", "g_root", new BigDecimal("1"), "weighted_sum");
        Scheme.Group k3 = evalGroup("g_k3", "k3", "g_root", new BigDecimal("1"), "weighted_sum");
        root.setFormula("case_range({param.hc_k1}, 0, 0.9, 0.95, 1, 1) * {grp.k2.total} * {grp.k3.total}");

        Scheme.Unit u2 = unit("u2", "g_k2", "uk2", new BigDecimal("100"), "avg");
        Scheme.Unit u3 = unit("u3", "g_k3", "uk3", new BigDecimal("100"), "avg");
        Scheme.Gitem i2 = gitem("gi2", "g_k2", "i_k2", "K2", new BigDecimal("100"),
                List.of(num("value", "v")));
        i2.getIndicator().setScoreformula("{grp.unit.item.i_k2.value}");
        Scheme.Gitem i3 = gitem("gi3", "g_k3", "i_k3", "K3", new BigDecimal("100"),
                List.of(num("value", "v")));
        i3.getIndicator().setScoreformula("{grp.unit.item.i_k3.value}");

        Scheme.RefLine line = new Scheme.RefLine();
        line.setGroupId("g_k1");
        line.setProkey("hc");
        line.setInstaggr("last");
        line.setMissingpolicy("zero");
        line.setWeight(new BigDecimal("1"));
        //resolvedScores 用于引用组分；本用例根公式用 param，ref 分独立给 0.95 验证引用组出分
        line.setResolvedScores(List.of(new BigDecimal("0.95")));

        s.setGroups(List.of(root, k1, k2, k3));
        s.setUnits(List.of(u2, u3));
        s.setGitems(List.of(i2, i3));
        s.setRefs(List.of(line));
        Scheme.ParamDef pd = new Scheme.ParamDef();
        pd.setKey("hc_k1");
        pd.setMissingpolicy("zero");
        s.setParamDefs(List.of(pd));

        EngineInput in = input(s,
                ticket("g_k2", "u2", item("gi2", "i_k2", "value", new BigDecimal("1"))),
                ticket("g_k3", "u3", item("gi3", "i_k3", "value", new BigDecimal("1"))));
        //组织绩效 0.95（落在 [0.9,1) → 映射 0.95）
        in.setParamValues(Map.of("hc_k1", new BigDecimal("0.95")));
        EngineOutput out = engine.evaluate(in);

        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        //case_range(0.95)=0.95；K2=1 K3=1 → 0.95
        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("0.9500")),
                "实际=" + out.getTotalScore());
        //引用组自身分=last=0.95
        assertEquals(0, out.getGroupTotals().get("k1").getScore().compareTo(new BigDecimal("0.95")));

        //参数缺失 + zero 策略 → case_range(0)=0，整分 0 且出 warning，不 pending
        in.setParamValues(Map.of());
        EngineOutput outZero = engine.evaluate(in);
        assertTrue(outZero.isComputable());
        assertEquals(0, outZero.getTotalScore().compareTo(BigDecimal.ZERO));
        assertTrue(outZero.getWarnings().stream().anyMatch(w -> "PARAM_ZERO".equals(w.getCode())));
    }

    /** 0 票 → NO_VOTE pending，totalScore=null */
    @Test
    void noVotePending() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_e", "u", new BigDecimal("100"), "avg");
        Scheme.Gitem gi = gitem("gi", "g_e", "i", "I", new BigDecimal("100"), List.of(num("value", "v")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        EngineOutput out = engine.evaluate(input(s));
        assertEquals(false, out.isComputable());
        assertEquals("NO_VOTE", out.getPendingReason());
        assertNull(out.getTotalScore());
    }

    /**
     * R24 诚实归因：根组公式引用的子组未出分（另一子组=空聚合静默无分）→ FORMULA_CHILD_MISSING，
     * 不再兜底误标 NO_VOTE"无有效样本"（真机案例：组 22 样本全有效出分 30，总分公式引用的兄弟组缺分，
     * 卡片却显示"无有效样本"造成矛盾观感）。节点树照算供查看：有数据的子组分仍在。
     */
    @Test
    void formulaChildMissingPendingNotNoVote() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "formula");
        root.setFormula("{grp.g_data.total} * 0.7 + {grp.g_empty.total} * 0.3");
        Scheme.Group data = evalGroup("g_data", "g_data", "g_root",
                new BigDecimal("100"), "weighted_sum");
        //空聚合组：无子组 → weightedAverage 空集 null，静默无分（不产生任何 pending）
        Scheme.Group empty = new Scheme.Group();
        empty.setId("g_empty");
        empty.setGrpkey("g_empty");
        empty.setName("空聚合");
        empty.setGrouptype("1");
        empty.setParentId("g_root");
        empty.setWeight(new BigDecimal("100"));
        empty.setChildaggr("weighted_sum");
        Scheme.Unit u = unit("u1", "g_data", "u001", new BigDecimal("100"), "avg");
        Scheme.Gitem gi = gitem("gi", "g_data", "i", "I", new BigDecimal("100"),
                List.of(num("value", "分")));
        s.setGroups(List.of(root, data, empty));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_data", "u1", item("gi", "i", "value", new BigDecimal("80")))));

        assertEquals(false, out.isComputable());
        assertEquals("FORMULA_CHILD_MISSING", out.getPendingReason());
        assertNull(out.getTotalScore());
        assertNotNull(out.getGroupTotals().get("g_data").getRaw(), "有数据的子组分应照算供查看");
    }

    /** R24 诚实归因：根组自身静默无分且树内无具体 pending → TOTAL_NULL（总分未出），不再误标 NO_VOTE */
    @Test
    void totalNullWhenRootSilentlyUnscored() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        s.setGroups(List.of(root));
        s.setUnits(List.of());
        s.setGitems(List.of());
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s));

        assertEquals(false, out.isComputable());
        assertEquals("TOTAL_NULL", out.getPendingReason());
        assertNull(out.getTotalScore());
    }

    /** R24 不抛栈：评价组公式引用不存在的坐标（nil 参与算术）→ 本组无分 null，引擎不 500。
     *  M3 善后：归因由笼统 TOTAL_NULL 收紧为 FORMULA_RUNTIME_ERROR（不抛栈纪律不变）。 */
    @Test
    void evalGroupFormulaNilNeverThrows() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_f", "g_f", "g_root",
                new BigDecimal("100"), "formula");
        eg.setFormula("{grp.nosuchunit.total} * 2");
        Scheme.Unit u = unit("u1", "g_f", "u001", new BigDecimal("100"), "avg");
        Scheme.Gitem gi = gitem("gi", "g_f", "i", "I", new BigDecimal("100"),
                List.of(num("value", "分")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_f", "u1", item("gi", "i", "value", new BigDecimal("80")))));

        assertEquals(false, out.isComputable());
        assertNull(out.getGroupTotals().get("g_f").getRaw(), "公式组自身应无分（nil 算术）");
        assertEquals("FORMULA_RUNTIME_ERROR", out.getPendingReason());
    }

    /**
     * R27 佐证值：无公式两数字值其一标佐证 → 单值直取仅取计分值
     * （佐证填了不参与、不再触发"多计分值无公式"防线）。
     */
    @Test
    void assistValueExcludedFromSingleValue() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root",
                new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_e", "u001", new BigDecimal("100"), "avg");
        Scheme.ValueDef aux = num("aux", "佐证值");
        aux.setAssist(true);
        Scheme.Gitem gi = gitem("gi", "g_e", "i", "I", new BigDecimal("100"),
                List.of(num("value", "分"), aux));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_e", "u1", item("gi", "i",
                        "value", new BigDecimal("80"), "aux", new BigDecimal("999")))));

        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("80.0000")),
                "佐证值 999 不应参与得分，实际=" + out.getTotalScore());
    }

    /**
     * R28 缺数不抛栈（真机案例：重挂指标后旧票 gitemId 失联 → 覆盖公式引用的值全空 →
     * Aviator null+null 500）：公式项无值 → 项分 null 不抛栈，有数据的其余项照算。
     */
    @Test
    void scoreFormulaWithMissingValuesNeverThrows() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root",
                new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_e", "u001", new BigDecimal("100"), "avg");
        //g1=正常项（票里有值）；g2=覆盖公式项，票里没有它的数据（旧 gitemId 失联等价形态）
        Scheme.Gitem g1 = gitem("gi1", "g_e", "i1", "I1", new BigDecimal("50"),
                List.of(num("value", "分")));
        Scheme.Gitem g2 = gitem("gi2", "g_e", "i2", "I2", new BigDecimal("50"),
                List.of(num("value", "分"), num("aux", "佐证")));
        g2.setScoreFormulaOverride("{grp.unit.item.i2.value} + {grp.unit.item.i2.aux}");
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(g1, g2));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        //票只填 g1；g2 无任何录入值
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_e", "u1", item("gi1", "i1", "value", new BigDecimal("80")))));

        assertTrue(out.isComputable(), "g2 无分不应拖垮整人，pending=" + out.getPendingReason());
        //票分=weighted(50:80, 50:null→跳过)=80
        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("80.0000")),
                "实际=" + out.getTotalScore());
        assertNull(out.getItemScores().stream()
                .filter(d -> "gi2".equals(d.getGitemId())).findAny().orElse(null).getScore(),
                "g2 项分应为 null（缺数置空非抛栈）");
    }

    /** R28 缺数不抛栈：指标汇总公式（FORMULA_ITEM）引用无分项 → 本票无分 null（NO_VOTE 承接） */
    @Test
    void itemAggrFormulaWithMissingItemNeverThrows() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root",
                new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_e", "u001", new BigDecimal("100"), "avg");
        //P4-F0：FORMULAITEM 在单元上（旧 {item.i1.total} 形态已废止，运行错→本票无分+warning）
        u.setItemagg("formula");
        u.setFormulaItem("{item.i1.total} + {item.i2.total}");
        Scheme.Gitem g1 = gitem("gi1", "g_e", "i1", "I1", new BigDecimal("50"),
                List.of(num("value", "分")));
        Scheme.Gitem g2 = gitem("gi2", "g_e", "i2", "I2", new BigDecimal("50"),
                List.of(num("value", "分")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(g1, g2));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        //票只有 g1 的值；i2 无分 → 公式 null+80 → 置 null → 票无分 → 单元 NO_VOTE
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_e", "u1", item("gi1", "i1", "value", new BigDecimal("80")))));

        assertEquals(false, out.isComputable());
        assertEquals("NO_VOTE", out.getPendingReason());
        assertNull(out.getTotalScore());
    }

    /**
     * R26 按票归属：同单元两票 → 票分/指标项分明细带单元内序号 seq 对齐 + 评价人标识，
     * 树形明细据此把指标项挂回各自样本之下（指标项长在票里，不与样本平级）。
     */
    @Test
    void ticketAndItemDetailsCarrySeqAndRaterKey() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root",
                new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_e", "u001", new BigDecimal("100"), "avg");
        Scheme.Gitem gi = gitem("gi", "g_e", "i", "I", new BigDecimal("100"),
                List.of(num("value", "分")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        RawTicket t1 = ticket("g_e", "u1", item("gi", "i", "value", new BigDecimal("80")));
        t1.setRaterKey("张三");
        RawTicket t2 = ticket("g_e", "u1", item("gi", "i", "value", new BigDecimal("90")));
        t2.setRaterKey("李四");
        EngineOutput out = engine.evaluate(input(s, t1, t2));

        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        assertEquals(2, out.getTicketScores().size());
        assertEquals(0, out.getTicketScores().get(0).getSeq());
        assertEquals("张三", out.getTicketScores().get(0).getRaterKey());
        assertEquals(1, out.getTicketScores().get(1).getSeq());
        assertEquals("李四", out.getTicketScores().get(1).getRaterKey());
        assertEquals(2, out.getItemScores().size());
        assertEquals(0, out.getItemScores().get(0).getSeq(), "首票指标项 seq 应与票对齐");
        assertEquals(1, out.getItemScores().get(1).getSeq(), "次票指标项 seq 应与票对齐");
    }

    private Scheme.Group refGroup(String id, String key, String parentId) {
        Scheme.Group g = new Scheme.Group();
        g.setId(id);
        g.setGrpkey(key);
        g.setName(key);
        g.setGrouptype("3");
        g.setParentId(parentId);
        g.setWeight(new BigDecimal("1"));
        g.setChildaggr("weighted_sum");
        return g;
    }

    /** M3 善后：根组公式引用不存在的坐标（nil 算术/除零同类运行错，发布期校验先拦、引擎兜底留痕）
     * → FORMULA_RUNTIME_ERROR，不能静默少算出总分再笼统标 TOTAL_NULL */
    @Test
    void rootFormulaRuntimeErrorIsNotSilent() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "formula");
        //g_none 不是真实子组：FORMULA_CHILD_MISSING 预检不涉及（真实子组 eg 有分），
        //env 内无此坐标→nil 参与算术抛错→catch 留痕
        root.setFormula("{grp.g_none.total} + 1");
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root",
                new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_e", "u001", new BigDecimal("100"), "avg");
        Scheme.Gitem gi = gitem("gi", "g_e", "i", "I", new BigDecimal("100"),
                List.of(num("value", "分")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_e", "u1", item("gi", "i", "value", new BigDecimal("80")))));

        assertEquals(false, out.isComputable());
        assertEquals("FORMULA_RUNTIME_ERROR", out.getPendingReason(),
                "公式运行错必须具体归因，不能静默出分或笼统 TOTAL_NULL");
        assertNull(out.getTotalScore());
    }

    /** M3 善后：票内汇总公式（FORMULA_ITEM）运行错 → warning 显影 + 该票剔除（单元 NO_VOTE 承接） */
    @Test
    void ticketFormulaRuntimeErrorWarnsAndDropsTicket() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root",
                new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_e", "u001", new BigDecimal("100"), "avg");
        //P4-F0：FORMULAITEM 在单元上，除零运行错→warning+该票剔除
        u.setItemagg("formula");
        u.setFormulaItem("{ind.i_x} / 0");
        Scheme.Gitem gi = gitem("gi", "g_e", "i_x", "I", new BigDecimal("100"),
                List.of(num("value", "分")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_e", "u1", item("gi", "i_x", "value", new BigDecimal("80")))));

        assertTrue(out.getWarnings().stream()
                        .anyMatch(w -> "FORMULA_ITEM_ERROR".equals(w.getCode())),
                "票公式除零必须出 warning，warnings=" + out.getWarnings());
        assertEquals(false, out.isComputable());
        assertEquals("NO_VOTE", out.getPendingReason());
    }

    /**
     * L1 善后：子组引用判定词边界——grpkey g1/g10 互不为前缀引用。
     * 根公式只引 {grp.g10.total}（g10 出分 90），g1 无票；裸 contains 会把 "grp.g10"
     * 误判为引用了缺失子组 g1（FORMULA_CHILD_MISSING 误报）。正确行为：正常出分 91。
     */
    @Test
    void childReferenceWordBoundaryG1vsG10() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "formula");
        root.setFormula("{grp.g10.total} + 1");
        //g1=空聚合组（不挂单元→weighted 空集静默无分，自身不产 NO_VOTE；裸 contains 旧逻辑在此误报）
        Scheme.Group g1 = new Scheme.Group();
        g1.setId("gg1");
        g1.setGrpkey("g1");
        g1.setName("空");
        g1.setGrouptype("1");
        g1.setParentId("g_root");
        g1.setWeight(new BigDecimal("100"));
        g1.setChildaggr("weighted_sum");
        Scheme.Group g10 = evalGroup("gg10", "g10", "g_root",
                new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u10 = unit("u10", "gg10", "u10", new BigDecimal("100"), "avg");
        Scheme.Gitem gi = gitem("gi10", "gg10", "i10", "I", new BigDecimal("100"),
                List.of(num("value", "分")));
        s.setGroups(List.of(root, g1, g10));
        s.setUnits(List.of(u10));
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("gg10", "u10", item("gi10", "i10", "value", new BigDecimal("90")))));

        assertTrue(out.isComputable(), "g1 未被引用，其缺分不应误报，pending=" + out.getPendingReason());
        assertEquals(0, out.getTotalScore().compareTo(new BigDecimal("91.0000")),
                "实际=" + out.getTotalScore());
    }

    private Scheme.ValueDef textVal(String key, String name) {
        Scheme.ValueDef v = new Scheme.ValueDef();
        v.setValuekey(key);
        v.setName(name);
        v.setValuetype("1");
        return v;
    }

    private RawTicket.RawItem dynamicItem(String gitemId, String indkey, RawTicket.RawRow... rows) {
        RawTicket.RawItem it = new RawTicket.RawItem();
        it.setGitemId(gitemId);
        it.setIndkey(indkey);
        it.setRows(List.of(rows));
        return it;
    }

    /**动态行（score/weight 两值，行间聚合变量测试用）*/
    private RawTicket.RawRow scoreWeightRow(String score, String weight) {
        RawTicket.RawRow r = new RawTicket.RawRow();
        r.setDynId("d_" + score + "_" + weight);
        r.setValues(java.util.Map.of("score", new BigDecimal(score), "weight", new BigDecimal(weight)));
        return r;
    }

    private RawTicket.RawRow row(BigDecimal score, BigDecimal weight, String content) {
        RawTicket.RawRow r = new RawTicket.RawRow();
        r.setDynId("d_" + System.identityHashCode(r));
        r.setValues(java.util.Map.of(
                "qty_score", score, "weight", weight, "content", content));
        return r;
    }

    /**纯收集组（唯一指标仅文本值，无计分值）：有样本但不出分，良性 pending=NO_SCORABLE，
     *  不误报 NO_VOTE"无有效样本"，票也不算残票丢弃（2026-11-04 真机拍板）。*/
    @Test
    void pureCollectionGroupGivesNoScorableNotNoVote() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_c", "g_c", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_c", "u001", new BigDecimal("100"), "avg");
        Scheme.ValueDef text = new Scheme.ValueDef();
        text.setValuekey("content");
        text.setName("工作内容");
        text.setValuetype("1");
        Scheme.Gitem g = gitem("gi1", "g_c", "i_c", "收集项", new BigDecimal("100"), List.of(text));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(g));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineInput in = input(s,
                ticket("g_c", "u1", item("gi1", "i_c", "content", "阿三发射点")));
        EngineOutput out = engine.evaluate(in);

        //票有效（非残票，不因无计分值被丢弃）
        assertEquals(0, in.getDroppedTickets().size());
        //单元良性归因"无计分指标"而非"无有效样本"；总分不出
        EngineOutput.UnitScore us = out.getUnitScores().get("g_c.u001");
        assertNotNull(us);
        assertEquals("NO_SCORABLE", us.getPendingReason());
        assertNull(out.getTotalScore());
        assertFalse(out.isComputable());
    }

    /**
     * 公式引用纯收集子组（结构上永不出分，2026-11-05 真机拍板方案一）：
     * pending=FORMULA_CHILD_NON_SCORABLE 且 warning 点名具体子组；数据子组照常出分供查看。
     * 与 FORMULA_CHILD_MISSING（该出分但缺数据）区分。
     */
    @Test
    void formulaChildNonScorablePendingWithNamedWarning() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "formula");
        root.setFormula("{grp.g_data.total} + {grp.g_collect.total}");
        Scheme.Group data = evalGroup("g_data", "g_data", "g_root",
                new BigDecimal("100"), "weighted_sum");
        Scheme.Group collect = evalGroup("g_collect", "g_collect", "g_root",
                new BigDecimal("0"), "weighted_sum");
        collect.setName("合理化建议");
        Scheme.Unit u1 = unit("u1", "g_data", "u001", new BigDecimal("100"), "avg");
        Scheme.Unit u2 = unit("u2", "g_collect", "u002", new BigDecimal("100"), "avg");
        Scheme.Gitem gi = gitem("gi", "g_data", "i", "业绩项",
                new BigDecimal("100"), List.of(num("value", "分")));
        Scheme.ValueDef text = new Scheme.ValueDef();
        text.setValuekey("content");
        text.setName("建议内容");
        text.setValuetype("1");
        Scheme.Gitem giText = gitem("gi2", "g_collect", "it", "建议项",
                new BigDecimal("100"), List.of(text));
        s.setGroups(List.of(root, data, collect));
        s.setUnits(List.of(u1, u2));
        s.setGitems(List.of(gi, giText));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_data", "u1", item("gi", "i", "value", new BigDecimal("80"))),
                ticket("g_collect", "u2", item("gi2", "it", "content", "阿三发射点"))));

        assertEquals(false, out.isComputable());
        assertEquals("FORMULA_CHILD_NON_SCORABLE", out.getPendingReason());
        assertNull(out.getTotalScore());
        EngineOutput.Warning w = out.getWarnings().stream()
                .filter(x -> "FORMULA_CHILD_NON_SCORABLE".equals(x.getCode()))
                .findFirst().orElse(null);
        assertNotNull(w, "应产出点名 warning");
        assertTrue(w.getMessage().contains("g_collect") && w.getMessage().contains("合理化建议"),
                "warning 应点名纯收集子组:" + w.getMessage());
        assertNotNull(out.getGroupTotals().get("g_data").getRaw(), "有数据的子组分应照算供查看");
    }

    /**
     * R45：根公式引用子组权重 {grp.key.weight}（百分制 /100），权重调整不需改公式。
     * 两评价组权重 60/40，票分 80/90 → 80*0.6+90*0.4=84。
     */
    @Test
    void groupWeightUsableInChildFormula() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "formula");
        root.setFormula("{grp.g_a.total}*{grp.g_a.weight}/100"
                + "+{grp.g_b.total}*{grp.g_b.weight}/100");
        Scheme.Group ga = evalGroup("g_a", "g_a", "g_root", new BigDecimal("60"), "weighted_sum");
        Scheme.Group gb = evalGroup("g_b", "g_b", "g_root", new BigDecimal("40"), "weighted_sum");
        Scheme.Unit ua = unit("u_a", "g_a", "ua", new BigDecimal("100"), "avg");
        Scheme.Unit ub = unit("u_b", "g_b", "ub", new BigDecimal("100"), "avg");
        Scheme.Gitem gia = gitem("gi_a", "g_a", "ia", "甲项", new BigDecimal("100"),
                List.of(num("va", "甲分")));
        Scheme.Gitem gib = gitem("gi_b", "g_b", "ib", "乙项", new BigDecimal("100"),
                List.of(num("vb", "乙分")));
        s.setGroups(List.of(root, ga, gb));
        s.setUnits(List.of(ua, ub));
        s.setGitems(List.of(gia, gib));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_a", "u_a", item("gi_a", "ia", "va", new BigDecimal("80"))),
                ticket("g_b", "u_b", item("gi_b", "ib", "vb", new BigDecimal("90")))));

        assertTrue(out.isComputable());
        assertEquals(0, new BigDecimal("84").compareTo(out.getTotalScore()),
                "加权总分应为 84，实际=" + out.getTotalScore());
    }

    /**
     * R45：票内指标汇总公式引用指标权重 {weight.indkey}，与 {ind.indkey} 分数对称。
     * 两指标权重 60/40，项分 80/90 → 票分 84，单元一票 avg=84。
     */
    @Test
    void itemWeightUsableInTicketFormula() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_e", "u001", new BigDecimal("100"), "avg");
        u.setItemagg("formula");
        u.setFormulaItem("{ind.ia}*{weight.ia}/100+{ind.ib}*{weight.ib}/100");
        Scheme.Gitem gia = gitem("gi_a", "g_e", "ia", "甲项", new BigDecimal("60"),
                List.of(num("va", "甲分")));
        Scheme.Gitem gib = gitem("gi_b", "g_e", "ib", "乙项", new BigDecimal("40"),
                List.of(num("vb", "乙分")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gia, gib));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_e", "u1",
                        item("gi_a", "ia", "va", new BigDecimal("80")),
                        item("gi_b", "ib", "vb", new BigDecimal("90")))));

        assertTrue(out.isComputable());
        assertEquals(0, new BigDecimal("84").compareTo(out.getTotalScore()),
                "指标加权票分应为 84，实际=" + out.getTotalScore());
    }

    /**
     * F7-S2：票内汇总公式经 {val.指标key.值key} 直达各挂接的原始值槽（数字=录入值），
     * 支撑跨指标多值运算。两槽 10×8=80 → 票分/单元/组/根均 80，无 warning。
     */
    @Test
    void itemFormulaReachesRawValueSlots() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_e", "u001", new BigDecimal("100"), "avg");
        u.setItemagg("formula");
        u.setFormulaItem("{val.ia.va} * {val.ib.vb}");
        Scheme.Gitem gia = gitem("gi_a", "g_e", "ia", "甲项", new BigDecimal("60"),
                List.of(num("va", "数量")));
        Scheme.Gitem gib = gitem("gi_b", "g_e", "ib", "乙项", new BigDecimal("40"),
                List.of(num("vb", "单价")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gia, gib));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_e", "u1",
                        item("gi_a", "ia", "va", new BigDecimal("10")),
                        item("gi_b", "ib", "vb", new BigDecimal("8")))));

        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        assertEquals(0, out.getWarnings().size(), "不应有 warning：" + out.getWarnings());
        assertEquals(0, new BigDecimal("80").compareTo(out.getTotalScore()),
                "跨指标值槽运算应为 10×8=80，实际=" + out.getTotalScore());
    }

    /**
     * F7-S2：val 引用的值槽没人填 → 缺坐标参与算术抛错 → 本票无分（FORMULA_ITEM_ERROR 显影），
     * 单元 NO_VOTE 承接、整人不出分；严禁拿 0 顶替伪装正常成绩（N20 同口径）。
     */
    @Test
    void itemFormulaValMissingGoesPendingNoFakeZero() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_e", "u001", new BigDecimal("100"), "avg");
        u.setItemagg("formula");
        u.setFormulaItem("{val.ia.va} * {val.ib.vb}");
        Scheme.Gitem gia = gitem("gi_a", "g_e", "ia", "甲项", new BigDecimal("60"),
                List.of(num("va", "数量")));
        Scheme.Gitem gib = gitem("gi_b", "g_e", "ib", "乙项", new BigDecimal("40"),
                List.of(num("vb", "单价")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gia, gib));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        //只填甲项值槽，乙项缺失
        EngineOutput out = engine.evaluate(input(s,
                ticket("g_e", "u1", item("gi_a", "ia", "va", new BigDecimal("10")))));

        assertFalse(out.isComputable());
        assertEquals("NO_VOTE", out.getPendingReason());
        assertNull(out.getTotalScore());
        assertTrue(out.getWarnings().stream()
                        .anyMatch(w -> "FORMULA_ITEM_ERROR".equals(w.getCode())),
                "缺值须显影 FORMULA_ITEM_ERROR，实际=" + out.getWarnings());
    }

    /** 单选型值槽构造：选项档分由 RowFolder 归约，val 取的是档分不是选项文字 */
    private Scheme.ValueDef optionValue(String key, String name, String optValue, BigDecimal score) {
        Scheme.ValueDef v = new Scheme.ValueDef();
        v.setValuekey(key);
        v.setName(name);
        v.setValuetype("11");
        Scheme.OptionDef o = new Scheme.OptionDef();
        o.setLabel("档一");
        o.setValue(optValue);
        o.setScore(score);
        v.setOptions(List.of(o));
        return v;
    }

    /**
     * F7-S2：单选型值槽经 val 参与公式时取选项档分。票选 "a"（档分 8），10×8=80。
     */
    @Test
    void itemFormulaValOptionUsesOptionScore() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_e", "u001", new BigDecimal("100"), "avg");
        u.setItemagg("formula");
        u.setFormulaItem("{val.ia.va} * {val.ib.vb}");
        Scheme.Gitem gia = gitem("gi_a", "g_e", "ia", "甲项", new BigDecimal("60"),
                List.of(num("va", "数量")));
        Scheme.Gitem gib = gitem("gi_b", "g_e", "ib", "乙项", new BigDecimal("40"),
                List.of(optionValue("vb", "评级", "a", new BigDecimal("8"))));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gia, gib));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                ticket("g_e", "u1",
                        item("gi_a", "ia", "va", new BigDecimal("10")),
                        item("gi_b", "ib", "vb", "a"))));

        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        assertEquals(0, new BigDecimal("80").compareTo(out.getTotalScore()),
                "选项档分 8 参与运算应为 10×8=80，实际=" + out.getTotalScore());
    }

    /**
     * R46：根组非公式聚合（weighted_sum）时系数自动乘入总分，无需公式引用。
     * 两组 60/40、票分 80/90 → 加权 84，coef=1.1 → 92.4；coefApplied 留痕。
     */
    @Test
    void coefAutoAppliedToNonFormulaRoot() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        Scheme.Group ga = evalGroup("g_a", "g_a", "g_root", new BigDecimal("60"), "weighted_sum");
        Scheme.Group gb = evalGroup("g_b", "g_b", "g_root", new BigDecimal("40"), "weighted_sum");
        Scheme.Unit ua = unit("u_a", "g_a", "ua", new BigDecimal("100"), "avg");
        Scheme.Unit ub = unit("u_b", "g_b", "ub", new BigDecimal("100"), "avg");
        Scheme.Gitem gia = gitem("gi_a", "g_a", "ia", "甲项", new BigDecimal("100"),
                List.of(num("va", "甲分")));
        Scheme.Gitem gib = gitem("gi_b", "g_b", "ib", "乙项", new BigDecimal("100"),
                List.of(num("vb", "乙分")));
        s.setGroups(List.of(root, ga, gb));
        s.setUnits(List.of(ua, ub));
        s.setGitems(List.of(gia, gib));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineInput in = input(s,
                ticket("g_a", "u_a", item("gi_a", "ia", "va", new BigDecimal("80"))),
                ticket("g_b", "u_b", item("gi_b", "ib", "vb", new BigDecimal("90"))));
        in.getPerson().setCoef(new BigDecimal("1.1"));
        EngineOutput out = engine.evaluate(in);

        assertTrue(out.isComputable());
        assertEquals(0, new BigDecimal("92.4").compareTo(out.getTotalScore()),
                "自动乘系数后总分应为 92.4，实际=" + out.getTotalScore());
        assertEquals(0, new BigDecimal("1.1").compareTo(out.getCoefApplied()),
                "coefApplied 应留痕 1.1");
        //子组分不含系数（只在总分层作用一次）
        assertEquals(0, new BigDecimal("80").compareTo(out.getGroupTotals().get("g_a").getScore()));
    }

    /** R46：系数放大撞根组 MAXSCORE 仍受钳制（拍板口径）：95×1.2=114 → 100 */
    @Test
    void coefAutoAppliedThenClampedByMaxscore() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "weighted_sum");
        root.setMaxscore(new BigDecimal("100"));
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_e", "u001", new BigDecimal("100"), "avg");
        Scheme.Gitem gi = gitem("gi", "g_e", "i", "项", new BigDecimal("100"),
                List.of(num("v", "分")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineInput in = input(s, ticket("g_e", "u1", item("gi", "i", "v", new BigDecimal("95"))));
        in.getPerson().setCoef(new BigDecimal("1.2"));
        EngineOutput out = engine.evaluate(in);

        assertTrue(out.isComputable());
        assertEquals(0, new BigDecimal("100").compareTo(out.getTotalScore()),
                "撞上限应钳到 100，实际=" + out.getTotalScore());
    }

    /** R46：根组公式模式不自动乘系数（维持 {sheet.coef} 显式引用语义），coefApplied=null */
    @Test
    void formulaRootNotAutoMultipliedByCoef() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup("g_root", "formula");
        root.setFormula("{grp.g_e.total}");
        Scheme.Group eg = evalGroup("g_e", "g_e", "g_root", new BigDecimal("100"), "weighted_sum");
        Scheme.Unit u = unit("u1", "g_e", "u001", new BigDecimal("100"), "avg");
        Scheme.Gitem gi = gitem("gi", "g_e", "i", "项", new BigDecimal("100"),
                List.of(num("v", "分")));
        s.setGroups(List.of(root, eg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineInput in = input(s, ticket("g_e", "u1", item("gi", "i", "v", new BigDecimal("80"))));
        in.getPerson().setCoef(new BigDecimal("1.1"));
        EngineOutput out = engine.evaluate(in);

        assertTrue(out.isComputable());
        assertEquals(0, new BigDecimal("80").compareTo(out.getTotalScore()),
                "公式根组不应自动乘系数，实际=" + out.getTotalScore());
        assertNull(out.getCoefApplied(), "公式模式 coefApplied 应为 null");
    }
}
