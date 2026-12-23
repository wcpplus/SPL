package org.farm2.perf.engine;

import org.farm2.perf.engine.model.CalcTrace;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F7-S2 共评组（GROUPTYPE=4）引擎黄金例：合成票项分、N20 完整性闸、case 4 组聚合、
 * val 坐标组公式、环评/共评混合树。本地 builder 范式同 PerfScoreEngineGoldenTest。
 */
class PerfScoreEngineSharedTest {

    private final PerfScoreEngine engine = new PerfScoreEngine();

    /*-------------------------------- builder --------------------------------*/

    private Scheme.ValueDef num(String key, String name) {
        Scheme.ValueDef v = new Scheme.ValueDef();
        v.setValuekey(key);
        v.setName(name);
        v.setValuetype("3");
        v.setScale(2);
        return v;
    }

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

    private Scheme.Gitem gitem(String id, String gid, String indkey, BigDecimal weight,
                                List<Scheme.ValueDef> values) {
        Scheme.Gitem g = new Scheme.Gitem();
        g.setId(id);
        g.setGroupId(gid);
        g.setIndkey(indkey);
        g.setIndname(indkey);
        g.setWeight(weight);
        g.setDynamicadd("0");
        g.setValues(values);
        Scheme.Indicator ind = new Scheme.Indicator();
        ind.setIndid("ind_" + id);
        ind.setIndkey(indkey);
        g.setIndicator(ind);
        return g;
    }

    private Scheme.Group rootGroup() {
        Scheme.Group g = new Scheme.Group();
        g.setId("g_root");
        g.setGrpkey("g001");
        g.setName("总分");
        g.setGrouptype("1");
        g.setParentId(null);
        g.setChildaggr("weighted_sum");
        return g;
    }

    private Scheme.Group sharedGroup(String id, String key, String childaggr) {
        Scheme.Group g = new Scheme.Group();
        g.setId(id);
        g.setGrpkey(key);
        g.setName(key);
        g.setGrouptype("4");
        g.setParentId("g_root");
        g.setWeight(new BigDecimal("100"));
        g.setChildaggr(childaggr);
        return g;
    }

    private Scheme.Group evalGroup(String id, String key, BigDecimal weight) {
        Scheme.Group g = new Scheme.Group();
        g.setId(id);
        g.setGrpkey(key);
        g.setName(key);
        g.setGrouptype("2");
        g.setParentId("g_root");
        g.setWeight(weight);
        g.setChildaggr("weighted_sum");
        return g;
    }

    private Scheme.Unit unit(String id, String gid, String key) {
        Scheme.Unit u = new Scheme.Unit();
        u.setId(id);
        u.setGroupId(gid);
        u.setUnitkey(key);
        u.setName(key);
        u.setWeight(new BigDecimal("100"));
        u.setUnitaggr("avg");
        u.setItemagg("weighted_sum");
        u.setSkipped(false);
        return u;
    }

    private RawTicket.RawItem rawItem(String gitemId, String indkey, Object... kv) {
        Map<String, Object> vals = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            vals.put((String) kv[i], kv[i + 1]);
        }
        RawTicket.RawRow row = new RawTicket.RawRow();
        row.setDynId("NONE");
        row.setValues(vals);
        RawTicket.RawItem it = new RawTicket.RawItem();
        it.setGitemId(gitemId);
        it.setIndkey(indkey);
        it.setRows(List.of(row));
        return it;
    }

    private RawTicket sharedTicket(String groupId, RawTicket.RawItem... items) {
        RawTicket t = new RawTicket();
        t.setGroupId(groupId);
        t.setUnitId("NONE");
        t.setRaterKey("SHARED");
        t.setItems(List.of(items));
        return t;
    }

    private RawTicket ticket(String gid, String uid, RawTicket.RawItem... items) {
        RawTicket t = new RawTicket();
        t.setGroupId(gid);
        t.setUnitId(uid);
        t.setItems(List.of(items));
        return t;
    }

    private EngineInput input(Scheme s, List<RawTicket> votes, List<RawTicket> shared) {
        EngineInput in = new EngineInput();
        in.setScheme(s);
        EngineInput.Person p = new EngineInput.Person();
        p.setObjkey("u1");
        p.setCoef(BigDecimal.ONE);
        in.setPerson(p);
        in.setParamValues(Map.of());
        TicketNormalizer.Result nr = new TicketNormalizer(s, Map.of()).normalize(votes);
        in.setVotes(nr.votes());
        in.setDroppedTickets(nr.dropped());
        in.setSharedTickets(shared);
        in.setEvents(List.of());
        return in;
    }

    private EngineInput sharedInput(Scheme s, RawTicket... shared) {
        return input(s, List.of(), List.of(shared));
    }

    /*-------------------------------- 用例 --------------------------------*/

    @Test
    void sharedGroupWeightedSumProducesScoreWithoutUnitScores() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup();
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "weighted_sum");
        Scheme.Gitem gia = gitem("gi_a", "g_s", "ia", new BigDecimal("60"),
                List.of(num("va", "数量")));
        Scheme.Gitem gib = gitem("gi_b", "g_s", "ib", new BigDecimal("40"),
                List.of(num("vb", "单价")));
        s.setGroups(List.of(root, sg));
        s.setUnits(List.of());
        s.setGitems(List.of(gia, gib));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(sharedInput(s,
                sharedTicket("g_s",
                        rawItem("gi_a", "ia", "va", new BigDecimal("90")),
                        rawItem("gi_b", "ib", "vb", new BigDecimal("80")))));

        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        //项分 90/80 按权重 60/40 → 86
        assertEquals(0, new BigDecimal("86.0000").compareTo(out.getTotalScore()),
                "实际=" + out.getTotalScore());
        assertEquals(0, new BigDecimal("86").compareTo(out.getGroupTotals().get("g_shared").getScore()));
        //共评不产单元分；项分明细挂 unitId=NONE
        assertTrue(out.getUnitScores().isEmpty());
        assertEquals(2, out.getItemScores().size());
        assertTrue(out.getItemScores().stream().allMatch(d -> "NONE".equals(d.getUnitId())));
    }

    @Test
    void sharedGroupTraceHasMechanismNameOnGroupNode() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup();
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "weighted_sum");
        Scheme.Gitem gi = gitem("gi_a", "g_s", "ia", new BigDecimal("50"),
                List.of(num("va", "分数")));
        Scheme.Gitem giB = gitem("gi_b", "g_s", "ib", new BigDecimal("50"),
                List.of(num("vb", "分数")));
        s.setGroups(List.of(root, sg));
        s.setUnits(List.of());
        s.setGitems(List.of(gi, giB));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        EngineInput in = sharedInput(s, sharedTicket("g_s",
                rawItem("gi_a", "ia", "va", new BigDecimal("90")),
                rawItem("gi_b", "ib", "vb", new BigDecimal("100"))));
        in.setTraceEnabled(true);

        EngineOutput out = engine.evaluate(in);

        CalcTrace trace = out.getTraces().stream()
                .filter(t -> "group".equals(t.getStage()) && "g_s".equals(t.getGroupId()))
                .findFirst().orElseThrow();
        assertEquals("weighted_sum", trace.getMechanism());
        assertEquals("共评组按权重合计", trace.getMechanismName(),
                "算分详情顶部读取组节点 mechanismName，不能只写票级留痕");
        assertEquals("({ind.ia}×{weight.ia} + {ind.ib}×{weight.ib}) ÷ ({weight.ia}+{weight.ib})",
                trace.getFormulaTemplate(), "共评组每个指标都要保留自己的权重变量，不能退化成普通文字“权重”");
        assertTrue(trace.getExpression().contains("90"), "共评组节点必须直接带代入值计算式");
        assertTrue(trace.getExpression().contains("÷ (50+50)"), trace.getExpression());
        assertEquals(2, trace.getMembers().size());
        assertFalse(out.getTraces().stream().anyMatch(t -> "ticket".equals(t.getStage())),
                "共评树没有票层，不应再生成无法查看的票级聚合留痕");
    }

    @Test
    void directNumberItemTraceHasSimpleTemplateAndExpression() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup();
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "weighted_sum");
        Scheme.Gitem gi = gitem("gi_a", "g_s", "ia", new BigDecimal("100"),
                List.of(num("va", "分数")));
        s.setGroups(List.of(root, sg));
        s.setUnits(List.of());
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        EngineInput in = sharedInput(s, sharedTicket("g_s",
                rawItem("gi_a", "ia", "va", new BigDecimal("90"))));
        in.setTraceEnabled(true);

        EngineOutput out = engine.evaluate(in);

        CalcTrace trace = out.getTraces().stream()
                .filter(t -> "item".equals(t.getStage()) && "gi_a".equals(t.getGitemId()))
                .findFirst().orElseThrow();
        assertEquals("指标得分 = 分数（录入值）", trace.getFormulaTemplate());
        assertEquals("指标得分 = 90", trace.getExpression());
    }

    @Test
    void scoreFormulaItemTraceReplacesDirectNumberTemplateOnSuccess() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup();
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "weighted_sum");
        Scheme.Gitem gi = gitem("gi_a", "g_s", "ia", new BigDecimal("100"),
                List.of(num("va", "分数")));
        gi.getIndicator().setScoreformula("{grp.unit.item.ia.va} * 0.8");
        s.setGroups(List.of(root, sg));
        s.setUnits(List.of());
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        EngineInput in = sharedInput(s, sharedTicket("g_s",
                rawItem("gi_a", "ia", "va", new BigDecimal("90"))));
        in.setTraceEnabled(true);

        EngineOutput out = engine.evaluate(in);

        CalcTrace trace = out.getTraces().stream()
                .filter(t -> "item".equals(t.getStage()) && "gi_a".equals(t.getGitemId()))
                .findFirst().orElseThrow();
        assertEquals("score_formula", trace.getMechanism());
        assertNull(trace.getFormulaTemplate(), "自定义公式成功后不能继续显示数字直录的简单定义式");
        assertNull(trace.getExpression(), "自定义公式成功后不能继续显示数字直录的简单计算式");
        assertEquals("{grp.unit.item.ia.va} * 0.8", trace.getFormula());
        assertTrue(trace.getFormulaBound().contains("90"));
        assertEquals(0, new BigDecimal("72").compareTo(trace.getScore()));
    }

    /** 取指标项留痕的小辅助 */
    private CalcTrace itemTrace(EngineOutput out, String gitemId) {
        return out.getTraces().stream()
                .filter(t -> "item".equals(t.getStage()) && gitemId.equals(t.getGitemId()))
                .findFirst().orElseThrow();
    }

    private Scheme sharedScoreScheme(Scheme.Group sg, Scheme.Gitem... gitems) {
        Scheme s = new Scheme();
        s.setGroups(List.of(rootGroup(), sg));
        s.setUnits(List.of());
        s.setGitems(List.of(gitems));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        return s;
    }

    @Test
    void scoreFormulaMembersCarryTokenNameAndValue() {
        //跨指标引用：成员一坐标一行，token=完整坐标、名称=指标中文名·值名、取值=本次实际值
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "weighted_sum");
        Scheme.Gitem gia = gitem("gi_a", "g_s", "ia", new BigDecimal("60"),
                List.of(num("va", "实际值")));
        gia.setIndname("指标甲");
        Scheme.Gitem gib = gitem("gi_b", "g_s", "ib", new BigDecimal("40"),
                List.of(num("vb", "参考值")));
        gib.setIndname("指标乙");
        gia.getIndicator().setScoreformula("{grp.unit.item.ia.va} + {grp.unit.item.ib.vb}");
        Scheme s = sharedScoreScheme(sg, gia, gib);
        EngineInput in = sharedInput(s, sharedTicket("g_s",
                rawItem("gi_a", "ia", "va", new BigDecimal("90")),
                rawItem("gi_b", "ib", "vb", new BigDecimal("10"))));
        in.setTraceEnabled(true);

        CalcTrace trace = itemTrace(engine.evaluate(in), "gi_a");
        assertEquals(2, trace.getMembers().size());
        CalcTrace.Member self = trace.getMembers().get(0);
        assertEquals("{grp.unit.item.ia.va}", self.getToken());
        assertEquals("指标甲·实际值", self.getName());
        assertEquals(0, new BigDecimal("90").compareTo(self.getValue()));
        assertFalse(self.isMissing());
        CalcTrace.Member peer = trace.getMembers().get(1);
        assertEquals("{grp.unit.item.ib.vb}", peer.getToken());
        assertEquals("指标乙·参考值", peer.getName());
        assertEquals(0, new BigDecimal("10").compareTo(peer.getValue()));
    }

    @Test
    void scoreFormulaMembersDedupRepeatedCoordinates() {
        //同一坐标多次出现（截图同款 if 公式 target 出现 4 次）只留一行，按首次出现顺序
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "weighted_sum");
        Scheme.Gitem gi = gitem("gi_a", "g_s", "ia", new BigDecimal("100"),
                List.of(num("target", "目标值"), num("value", "实际完成值")));
        gi.setIndname("关键经营指标达成");
        gi.getIndicator().setScoreformula(
                "if({grp.unit.item.ia.target} == 0, 0, "
                        + "if({grp.unit.item.ia.value} / {grp.unit.item.ia.target} > 1, 100, "
                        + "{grp.unit.item.ia.value} / {grp.unit.item.ia.target} * 100))");
        Scheme s = sharedScoreScheme(sg, gi);
        EngineInput in = sharedInput(s, sharedTicket("g_s",
                rawItem("gi_a", "ia", "target", new BigDecimal("99"),
                        "value", new BigDecimal("99"))));
        in.setTraceEnabled(true);

        CalcTrace trace = itemTrace(engine.evaluate(in), "gi_a");
        assertEquals(2, trace.getMembers().size(), trace.getMembers().toString());
        assertEquals("{grp.unit.item.ia.target}", trace.getMembers().get(0).getToken());
        assertEquals("{grp.unit.item.ia.value}", trace.getMembers().get(1).getToken());
        assertEquals("关键经营指标达成·目标值", trace.getMembers().get(0).getName());
    }

    @Test
    void scoreFormulaMemberMissingCoordinateMarked() {
        //引用了未填值的坐标：成员保留一行、value=null、missing=true；缺数语义项下分 null
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "weighted_sum");
        Scheme.Gitem gi = gitem("gi_a", "g_s", "ia", new BigDecimal("100"),
                List.of(num("va", "已填值"), num("vb", "缺失值")));
        gi.getIndicator().setScoreformula("{grp.unit.item.ia.va} + {grp.unit.item.ia.vb}");
        Scheme s = sharedScoreScheme(sg, gi);
        EngineInput in = sharedInput(s, sharedTicket("g_s",
                rawItem("gi_a", "ia", "va", new BigDecimal("90"))));
        in.setTraceEnabled(true);

        CalcTrace trace = itemTrace(engine.evaluate(in), "gi_a");
        assertNull(trace.getScore(), "缺数语义下项分为 null");
        CalcTrace.Member missing = trace.getMembers().stream()
                .filter(x -> "{grp.unit.item.ia.vb}".equals(x.getToken())).findFirst().orElseThrow();
        assertTrue(missing.isMissing());
        assertNull(missing.getValue());
    }

    @Test
    void scoreFormulaAttrMemberShowsGoalNameAndValue() {
        //三级目标值属性坐标：成员名追加属性中文名，取值与属性坐标缺陷修复同源
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "weighted_sum");
        Scheme.Gitem gi = gitem("gi_a", "g_s", "ia", new BigDecimal("100"),
                List.of(num("va", "完成值")));
        gi.setIndname("客户续约率");
        gi.setTargetjson("{\"va\":{\"base\":60,\"target\":100,\"stretch\":120}}");
        gi.getIndicator().setScoreformula(
                "min({grp.unit.item.ia.va} / {grp.unit.item.ia.va.targetval} * 100, 100)");
        Scheme s = sharedScoreScheme(sg, gi);
        EngineInput in = sharedInput(s, sharedTicket("g_s",
                rawItem("gi_a", "ia", "va", new BigDecimal("90"))));
        in.setTraceEnabled(true);

        CalcTrace trace = itemTrace(engine.evaluate(in), "gi_a");
        assertEquals(0, new BigDecimal("90").compareTo(trace.getScore()), "90/100*100=90");
        CalcTrace.Member attr = trace.getMembers().stream()
                .filter(x -> "{grp.unit.item.ia.va.targetval}".equals(x.getToken()))
                .findFirst().orElseThrow();
        assertEquals("客户续约率·完成值·目标值", attr.getName());
        assertEquals(0, new BigDecimal("100").compareTo(attr.getValue()));
        assertFalse(attr.isMissing());
    }

    @Test
    void scoreFormulaFailureStillAssemblesMembers() {
        //执行失败（除零）：项分 null、备注记原因，成员仍按公式装配（真实取值 0 不标 missing）
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "weighted_sum");
        Scheme.Gitem gi = gitem("gi_a", "g_s", "ia", new BigDecimal("100"),
                List.of(num("va", "除数")));
        gi.getIndicator().setScoreformula("100 / {grp.unit.item.ia.va}");
        Scheme s = sharedScoreScheme(sg, gi);
        EngineInput in = sharedInput(s, sharedTicket("g_s",
                rawItem("gi_a", "ia", "va", new BigDecimal("0"))));
        in.setTraceEnabled(true);

        CalcTrace trace = itemTrace(engine.evaluate(in), "gi_a");
        assertNull(trace.getScore());
        assertTrue(trace.getNotes().stream().anyMatch(n -> n.contains("公式执行失败")));
        assertEquals(1, trace.getMembers().size());
        CalcTrace.Member m = trace.getMembers().get(0);
        assertEquals("{grp.unit.item.ia.va}", m.getToken());
        assertEquals(0, BigDecimal.ZERO.compareTo(m.getValue()));
        assertFalse(m.isMissing(), "0 是真实取值，不是缺失");
    }

    @Test
    void sharedGroupFormulaReachesValCoordinates() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup();
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "formula");
        sg.setFormula("{val.ia.va} * {val.ib.vb}");
        Scheme.Gitem gia = gitem("gi_a", "g_s", "ia", new BigDecimal("60"),
                List.of(num("va", "数量")));
        Scheme.Gitem gib = gitem("gi_b", "g_s", "ib", new BigDecimal("40"),
                List.of(num("vb", "单价")));
        s.setGroups(List.of(root, sg));
        s.setUnits(List.of());
        s.setGitems(List.of(gia, gib));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineInput in = sharedInput(s,
                sharedTicket("g_s",
                        rawItem("gi_a", "ia", "va", new BigDecimal("10")),
                        rawItem("gi_b", "ib", "vb", new BigDecimal("8"))));
        in.setTraceEnabled(true);
        EngineOutput out = engine.evaluate(in);

        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        assertEquals(0, new BigDecimal("80").compareTo(out.getTotalScore()),
                "val 跨指标运算 10×8=80，实际=" + out.getTotalScore());
        CalcTrace trace = out.getTraces().stream()
                .filter(t -> "group".equals(t.getStage()) && "g_s".equals(t.getGroupId()))
                .findFirst().orElseThrow();
        assertEquals("共评组自定义公式", trace.getMechanismName());
        assertEquals("{val.ia.va} * {val.ib.vb}", trace.getFormula());
        assertTrue(trace.getFormulaBound().contains("10"));
    }

    @Test
    void sharedGroupHalfFilledGoesIncompletePending() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup();
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "weighted_sum");
        Scheme.Gitem gia = gitem("gi_a", "g_s", "ia", new BigDecimal("60"),
                List.of(num("va", "数量")));
        Scheme.Gitem gib = gitem("gi_b", "g_s", "ib", new BigDecimal("40"),
                List.of(num("vb", "单价")));
        s.setGroups(List.of(root, sg));
        s.setUnits(List.of());
        s.setGitems(List.of(gia, gib));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        //只填甲项，乙项必需槽缺失
        EngineOutput out = engine.evaluate(sharedInput(s,
                sharedTicket("g_s", rawItem("gi_a", "ia", "va", new BigDecimal("90")))));

        assertFalse(out.isComputable());
        assertEquals("INCOMPLETE_SHARED", out.getPendingReason());
        assertNull(out.getTotalScore());
        assertNull(out.getGroupTotals().get("g_shared").getScore());
        assertTrue(out.getWarnings().stream()
                        .anyMatch(w -> "INCOMPLETE_SHARED".equals(w.getCode())
                                && w.getMessage().contains("ib")),
                "warning 须点名缺失指标，实际=" + out.getWarnings());
        //不拿 0 凑分：两项明细都挂（甲项 90 如实产出、乙项 null 未出分），但组不重新归一出分
        assertEquals(2, out.getItemScores().size());
        EngineOutput.ItemScoreDetail detailA = out.getItemScores().stream()
                .filter(d -> "gi_a".equals(d.getGitemId())).findFirst().orElseThrow();
        EngineOutput.ItemScoreDetail detailB = out.getItemScores().stream()
                .filter(d -> "gi_b".equals(d.getGitemId())).findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("90").compareTo(detailA.getScore()));
        assertNull(detailB.getScore());
    }

    @Test
    void sharedGroupWithoutTicketGoesIncompletePending() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup();
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "weighted_sum");
        Scheme.Gitem gia = gitem("gi_a", "g_s", "ia", new BigDecimal("100"),
                List.of(num("va", "数量")));
        s.setGroups(List.of(root, sg));
        s.setUnits(List.of());
        s.setGitems(List.of(gia));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(sharedInput(s));

        assertFalse(out.isComputable());
        assertEquals("INCOMPLETE_SHARED", out.getPendingReason());
        assertNull(out.getTotalScore());
    }

    @Test
    void multipleSharedGroupsKeepTheirOwnItemTraces() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup();
        Scheme.Group first = sharedGroup("g_s1", "g_shared1", "weighted_sum");
        Scheme.Group second = sharedGroup("g_s2", "g_shared2", "weighted_sum");
        Scheme.Gitem formulaItem = gitem("gi_formula", "g_s1", "ia", new BigDecimal("100"),
                List.of(num("va", "分数")));
        formulaItem.getIndicator().setScoreformula("{grp.unit.item.ia.va} * 0.8");
        Scheme.Gitem directItem = gitem("gi_direct", "g_s2", "ib", new BigDecimal("100"),
                List.of(num("vb", "分数")));
        s.setGroups(List.of(root, first, second));
        s.setUnits(List.of());
        s.setGitems(List.of(formulaItem, directItem));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        EngineInput in = sharedInput(s,
                sharedTicket("g_s1", rawItem("gi_formula", "ia", "va", new BigDecimal("90"))),
                sharedTicket("g_s2", rawItem("gi_direct", "ib", "vb", new BigDecimal("100"))));
        in.setTraceEnabled(true);

        EngineOutput out = engine.evaluate(in);

        assertEquals(0, new BigDecimal("86").compareTo(out.getTotalScore()),
                "两组得分 72/100 等权合成 86，留痕修复不得改变算分");
        CalcTrace formulaTrace = out.getTraces().stream()
                .filter(t -> "item".equals(t.getStage()) && "gi_formula".equals(t.getGitemId()))
                .findFirst().orElseThrow();
        assertEquals("g_s1", formulaTrace.getGroupId(),
                "后算第二组时不得把第一组的自定义公式留痕改挂到第二组");
        assertEquals("score_formula", formulaTrace.getMechanism());
        assertNull(formulaTrace.getFormulaTemplate());
        assertNull(formulaTrace.getExpression());
        CalcTrace directTrace = out.getTraces().stream()
                .filter(t -> "item".equals(t.getStage()) && "gi_direct".equals(t.getGitemId()))
                .findFirst().orElseThrow();
        assertEquals("g_s2", directTrace.getGroupId());
        assertEquals("指标得分 = 分数（录入值）", directTrace.getFormulaTemplate());
    }

    @Test
    void mixedEnvAndSharedGroupsUnderAggregateParent() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup();
        //环评组（2）权重 50：单元一票 70
        Scheme.Group eg = evalGroup("g_e", "g_env", new BigDecimal("50"));
        Scheme.Unit u = unit("u1", "g_e", "u001");
        Scheme.Gitem gie = gitem("gi_e", "g_e", "ie", new BigDecimal("100"),
                List.of(num("ve", "分")));
        //共评组（4）权重 50：合成票 90
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "weighted_sum");
        sg.setWeight(new BigDecimal("50"));
        Scheme.Gitem gis = gitem("gi_s", "g_s", "is", new BigDecimal("100"),
                List.of(num("vs", "分")));
        s.setGroups(List.of(root, eg, sg));
        s.setUnits(List.of(u));
        s.setGitems(List.of(gie, gis));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineOutput out = engine.evaluate(input(s,
                List.of(ticket("g_e", "u1", rawItem("gi_e", "ie", "ve", new BigDecimal("70")))),
                List.of(sharedTicket("g_s", rawItem("gi_s", "is", "vs", new BigDecimal("90"))))));

        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        assertEquals(0, new BigDecimal("70").compareTo(out.getGroupTotals().get("g_env").getScore()));
        assertEquals(0, new BigDecimal("90").compareTo(out.getGroupTotals().get("g_shared").getScore()));
        //根组按孩子权重 50/50 聚合：(70+90)/2=80
        assertEquals(0, new BigDecimal("80").compareTo(out.getTotalScore()),
                "实际=" + out.getTotalScore());
    }

    @Test
    void sharedGroupOptionScoreAndInitScore() {
        Scheme s = new Scheme();
        Scheme.Group root = rootGroup();
        Scheme.Group sg = sharedGroup("g_s", "g_shared", "weighted_sum");
        sg.setInitscore(new BigDecimal("5"));
        Scheme.Gitem gi = gitem("gi_o", "g_s", "io", new BigDecimal("100"),
                List.of(optionValue("grade", "评级", "a", new BigDecimal("80"))));
        s.setGroups(List.of(root, sg));
        s.setUnits(List.of());
        s.setGitems(List.of(gi));
        s.setRefs(List.of());
        s.setParamDefs(List.of());

        EngineInput in = sharedInput(s, sharedTicket("g_s", rawItem("gi_o", "io", "grade", "a")));
        in.setTraceEnabled(true);
        EngineOutput out = engine.evaluate(in);

        assertTrue(out.isComputable(), "pending=" + out.getPendingReason());
        //选项档分 80 + 起始分 5 = 85
        assertEquals(0, new BigDecimal("85").compareTo(out.getTotalScore()),
                "实际=" + out.getTotalScore());
        CalcTrace trace = out.getTraces().stream()
                .filter(t -> "item".equals(t.getStage()) && "gi_o".equals(t.getGitemId()))
                .findFirst().orElseThrow();
        assertEquals("指标得分 = 评级（所选档位的映射分）", trace.getFormulaTemplate());
        assertEquals("评级「档一」 → 80", trace.getExpression());
    }
}
