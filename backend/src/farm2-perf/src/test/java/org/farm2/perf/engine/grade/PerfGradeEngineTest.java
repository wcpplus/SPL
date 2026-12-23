package org.farm2.perf.engine.grade;

import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.grade.GradeBranch;
import org.farm2.perf.engine.model.grade.GradeEnvelope;
import org.farm2.perf.engine.model.grade.GradeNode;
import org.farm2.perf.engine.model.grade.GradeSlot;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F4 分档树引擎边界矩阵（详设 §11/§15；黄金值 10/03/01/06/17 的纯引擎形态）。
 * 成员直接构造 EngineOutput(totalScore)，不经过算分——定档纯函数独立可测。
 *
 * @author farm2-perf
 */
class PerfGradeEngineTest {

    private final PerfGradeEngine engine = new PerfGradeEngine();

    /*--------------------------------- builders ---------------------------------*/

    private RosterGradeContext.Member member(String key, String score) {
        return member(key, score, null, null);
    }

    private RosterGradeContext.Member member(String key, String score, String org, String post) {
        EngineInput.Person p = new EngineInput.Person();
        p.setObjkey(key);
        p.setCoef(BigDecimal.ONE);
        p.setOrgid(org);
        p.setPostid(post);
        EngineOutput out = new EngineOutput();
        out.setComputable(true);
        out.setWarnings(new ArrayList<>());
        out.setVetoFlags(new ArrayList<>());
        out.setItemScores(new ArrayList<>());
        out.setTicketScores(new ArrayList<>());
        BigDecimal bd = score == null ? null : new BigDecimal(score);
        out.setTotalScore(bd);
        EngineOutput.GroupScore gs = new EngineOutput.GroupScore();
        gs.setScore(bd);
        out.setGroupTotals(Map.of("g001", gs));
        RosterGradeContext.Member m = new RosterGradeContext.Member();
        m.setPerson(p);
        m.setOutput(out);
        m.setVotes(List.of());
        m.setEvents(new ArrayList<>());
        return m;
    }

    private void punish(RosterGradeContext.Member m, String type) {
        EngineInput.EventRow e = new EngineInput.EventRow();
        e.setType(type);
        m.setEvents(new ArrayList<>(m.getEvents()));
        m.getEvents().add(e);
    }

    private GradeBranch scoreBranch(String lo, String hi, GradeNode node) {
        GradeBranch b = new GradeBranch();
        b.setLo(lo == null ? null : new BigDecimal(lo));
        b.setHi(hi == null ? null : new BigDecimal(hi));
        b.setNode(node);
        return b;
    }

    private GradeBranch condBranch(String expr, GradeNode node) {
        GradeBranch b = new GradeBranch();
        b.setExpr(expr);
        b.setNode(node);
        return b;
    }

    private GradeBranch ratioBranch(String ratio, GradeNode node) {
        return ratioBranch(ratio, null, node);
    }

    private GradeBranch ratioBranch(String ratio, String qualExpr, GradeNode node) {
        GradeBranch b = new GradeBranch();
        GradeSlot slot = new GradeSlot();
        slot.setType("ratio");
        if (ratio != null) {
            slot.setMaxRatio(new BigDecimal(ratio));
        }
        b.setSlot(slot);
        b.setQualExpr(qualExpr);
        b.setNode(node);
        return b;
    }

    private GradeBranch lastBranch(int n, String qualExpr, GradeNode node) {
        GradeBranch b = new GradeBranch();
        GradeSlot slot = new GradeSlot();
        slot.setType("last");
        slot.setN(n);
        b.setSlot(slot);
        b.setQualExpr(qualExpr);
        b.setNode(node);
        return b;
    }

    private GradeBranch restBranch(GradeNode node) {
        GradeBranch b = new GradeBranch();
        GradeSlot slot = new GradeSlot();
        slot.setType("rest");
        b.setSlot(slot);
        b.setNode(node);
        return b;
    }

    private GradeEnvelope envelope(String distScope, GradeNode... roots) {
        GradeEnvelope e = new GradeEnvelope();
        e.setDistScope(distScope);
        e.setRoots(List.of(roots));
        return e;
    }

    private RosterGradeContext ctx(GradeEnvelope env, RosterGradeContext.Member... ms) {
        RosterGradeContext ctx = new RosterGradeContext();
        Scheme scheme = new Scheme();
        scheme.setParamDefs(List.of());
        ctx.setScheme(scheme);
        ctx.setEnvelope(env);
        ctx.setMembers(new ArrayList<>(List.of(ms)));
        return ctx;
    }

    private EngineOutput.GradeResult run(RosterGradeContext ctx, String key) {
        engine.derive(ctx);
        return ctx.getMembers().stream().filter(m -> m.getPerson().getObjkey().equals(key))
                .findFirst().orElseThrow().getOutput().getGrade();
    }

    private List<RosterGradeContext.Member> crowd(int n) {
        List<RosterGradeContext.Member> list = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            //第 i 名分数=101-i（100,99,…），保证有序不并列
            list.add(member("u" + String.format("%03d", i), String.valueOf(101 - i)));
        }
        return list;
    }

    /*--------------------------------- 分数归类 ---------------------------------*/

    @Test
    void scoreSplitLeftClosedRightOpen() {
        //[null,60)→D；[60,null)→A；边界 60 归高档
        GradeNode root = GradeNode.rule("score", List.of(
                scoreBranch(null, "60", GradeNode.leaf("D")),
                scoreBranch("60", null, GradeNode.leaf("A"))));
        var c = ctx(envelope("1", root),
                member("low", "59.99"), member("edge", "60"), member("high", "99"));
        assertEquals("D", run(c, "low").getFinalGrade());
        assertEquals("A", run(c, "edge").getFinalGrade());
        assertEquals("A", run(c, "high").getFinalGrade());
    }

    @Test
    void scoreGapIsNotEntered() {
        //只配 [60,80)→A，其余落口=不入档
        GradeNode root = GradeNode.rule("score", List.of(
                scoreBranch("60", "80", GradeNode.leaf("A"))));
        var c = ctx(envelope("1", root),
                member("a", "70"), member("below", "50"), member("above", "80"));
        assertEquals("A", run(c, "a").getFinalGrade());
        EngineOutput.GradeResult g = run(c, "above");
        assertTrue(g.isNotEntered());
        assertNull(g.getFinalGrade());
        assertTrue(g.getNotEnteredPath().get(g.getNotEnteredPath().size() - 1).contains("未落入"));
        assertTrue(run(c, "below").isNotEntered());
    }

    /*--------------------------------- 排序名额 ---------------------------------*/

    @Test
    void ratioTenTwentyRestOn100() {
        //10 号黄金值：A 10%、B 20% 独立取整不级联、rest C
        GradeNode root = GradeNode.rule("rank", List.of(
                ratioBranch("0.1", GradeNode.leaf("A")),
                ratioBranch("0.2", GradeNode.leaf("B")),
                restBranch(GradeNode.leaf("C"))));
        var members = crowd(100).toArray(RosterGradeContext.Member[]::new);
        var c = ctx(envelope("1", root), members);
        engine.derive(c);
        Map<String, String> grade = new java.util.LinkedHashMap<>();
        c.getMembers().forEach(m -> grade.put(m.getPerson().getObjkey(),
                m.getOutput().getGrade().getFinalGrade()));
        //前 10 A（100..91），11~30 名 B（90..71），其余 C——优秀档名额不级联扣减
        assertEquals("A", grade.get("u001"));
        assertEquals("A", grade.get("u010"));
        assertEquals("B", grade.get("u011"));
        assertEquals("B", grade.get("u030"));
        assertEquals("C", grade.get("u031"));
        assertEquals("C", grade.get("u100"));
        assertEquals(100, c.getMembers().get(0).getOutput().getGrade().getRosterSize());
    }

    /*R43：比例名额取整模式（rounding.quota）——1 人×10%=0.1 与 6 人×10%=0.6 两边界*/

    private GradeEnvelope roundingEnvelope(String mode) {
        GradeEnvelope e = envelope("1", GradeNode.rule("rank", List.of(
                ratioBranch("0.1", GradeNode.leaf("A")),
                restBranch(GradeNode.leaf("C")))));
        e.setQuotaRounding(mode);
        return e;
    }

    @Test
    void quotaRoundingSinglePersonTenPercent() {
        //0.1：四舍五入/向下→0 名额（落兜底 C）；向上→1（不足 1 按 1，A）
        assertEquals("C", run(ctx(roundingEnvelope("HALF_UP"), member("solo", "20")), "solo").getFinalGrade());
        assertEquals("C", run(ctx(roundingEnvelope("FLOOR"), member("solo", "20")), "solo").getFinalGrade());
        EngineOutput.GradeResult ceil = run(ctx(roundingEnvelope("CEILING"), member("solo", "20")), "solo");
        assertEquals("A", ceil.getFinalGrade());
    }

    @Test
    void quotaRoundingSixPeopleTenPercent() {
        //0.6：四舍五入/向上→1（榜首 A）；向下→0（全员 C，严格不超 10%）
        assertEquals("A", run(ctx(roundingEnvelope("HALF_UP"), crowd(6).toArray(
                RosterGradeContext.Member[]::new)), "u001").getFinalGrade());
        assertEquals("A", run(ctx(roundingEnvelope("CEILING"), crowd(6).toArray(
                RosterGradeContext.Member[]::new)), "u001").getFinalGrade());
        assertEquals("C", run(ctx(roundingEnvelope("FLOOR"), crowd(6).toArray(
                RosterGradeContext.Member[]::new)), "u001").getFinalGrade());
    }

    @Test
    void tiedOverflowKeepsAllBoundaryTies() {
        //quota=3，第 3、4 名同分 80→并列保留 4 人（宁超不斩）
        GradeNode root = GradeNode.rule("rank", List.of(
                ratioBranch("0.3", GradeNode.leaf("A")),
                restBranch(GradeNode.leaf("C"))));
        var c = ctx(envelope("1", root),
                member("p1", "100"), member("p2", "90"), member("p3", "80"),
                member("p4", "80"), member("p5", "70"), member("p6", "60"),
                member("p7", "50"), member("p8", "40"), member("p9", "30"),
                member("p10", "20"));
        engine.derive(c);
        Map<String, String> g = grades(c);
        assertEquals("A", g.get("p1"));
        assertEquals("A", g.get("p2"));
        assertEquals("A", g.get("p3"));
        assertEquals("A", g.get("p4"));
        assertEquals("C", g.get("p5"));
        EngineOutput.QuotaRow qr = c.getMembers().get(0).getOutput().getGrade().getQuotaRows().get(0);
        assertEquals(3, qr.getQuota());
        assertEquals(4, qr.getActual());
        assertTrue(qr.isTiedOverflow());
    }

    @Test
    void qualSkipFlowsToNextSlot() {
        //第 1 名有处分：A 名额 qualExpr=!has_event('PUNISH') 跳过，流入 rest 档
        GradeNode root = GradeNode.rule("rank", List.of(
                ratioBranch("0.3", "!has_event('PUNISH')", GradeNode.leaf("A")),
                restBranch(GradeNode.leaf("C"))));
        var ms = crowd(10);
        punish(ms.get(0), "PUNISH");//第 1 名
        var c = ctx(envelope("1", root), ms.toArray(RosterGradeContext.Member[]::new));
        engine.derive(c);
        Map<String, String> g = grades(c);
        assertEquals("C", g.get("u001"));//高分但资格不过
        assertEquals("A", g.get("u002"));
        assertEquals("A", g.get("u004"));
        //timeline 留 QUAL_SKIP
        boolean skipped = c.getMembers().get(0).getOutput().getGrade().getTimeline().stream()
                .anyMatch(t -> "QUAL_SKIP".equals(t.getAction()));
        assertTrue(skipped);
    }

    @Test
    void lastSlotCountsFromBottomAndRestMiddle() {
        //ratio 30% A + last 2 D + rest C：前 3 A、末 2 D、中间 5 C
        GradeNode root = GradeNode.rule("rank", List.of(
                ratioBranch("0.3", GradeNode.leaf("A")),
                lastBranch(2, null, GradeNode.leaf("D")),
                restBranch(GradeNode.leaf("C"))));
        var c = ctx(envelope("1", root), crowd(10).toArray(RosterGradeContext.Member[]::new));
        engine.derive(c);
        Map<String, String> g = grades(c);
        assertEquals("A", g.get("u001"));
        assertEquals("A", g.get("u003"));
        assertEquals("C", g.get("u004"));
        assertEquals("C", g.get("u008"));
        assertEquals("D", g.get("u009"));
        assertEquals("D", g.get("u010"));
    }

    @Test
    void lastSlotQualSkipsForward() {
        //last n=2 带资格：末位有处分跳过，继续向前找满 2 个合格者
        GradeNode root = GradeNode.rule("rank", List.of(
                lastBranch(2, "!has_event('PUNISH')", GradeNode.leaf("D")),
                restBranch(GradeNode.leaf("C"))));
        var ms = crowd(10);
        punish(ms.get(9), "PUNISH");//第 10 名（末位）
        var c = ctx(envelope("1", root), ms.toArray(RosterGradeContext.Member[]::new));
        engine.derive(c);
        Map<String, String> g = grades(c);
        assertEquals("C", g.get("u010"));//末位不合格，不进 D
        assertEquals("D", g.get("u009"));
        assertEquals("D", g.get("u008"));
        assertEquals("C", g.get("u007"));
    }

    @Test
    void tiedLastDropsAllBoundaryTies() {
        //last n=1，末两位同分→宁严勿漏两人都降
        GradeNode root = GradeNode.rule("rank", List.of(
                lastBranch(1, null, GradeNode.leaf("D")),
                restBranch(GradeNode.leaf("C"))));
        var c = ctx(envelope("1", root),
                member("a", "100"), member("b", "30"), member("x", "15"), member("y", "15"));
        engine.derive(c);
        Map<String, String> g = grades(c);
        assertEquals("D", g.get("x"));
        assertEquals("D", g.get("y"));
        assertEquals("C", g.get("b"));
    }

    @Test
    void noRestMeansUnhandledNotEntered() {
        //单比例名额无兜底：取 3 人，其余 7 人不入档（不是强行提人）
        GradeNode root = GradeNode.rule("rank", List.of(
                ratioBranch("0.3", GradeNode.leaf("A"))));
        var c = ctx(envelope("1", root), crowd(10).toArray(RosterGradeContext.Member[]::new));
        engine.derive(c);
        long inA = c.getMembers().stream()
                .filter(m -> "A".equals(m.getOutput().getGrade().getFinalGrade())).count();
        long notEntered = c.getMembers().stream()
                .filter(m -> m.getOutput().getGrade().isNotEntered()).count();
        assertEquals(3, inA);
        assertEquals(7, notEntered);
    }

    @Test
    void quotaNotFilledNeverPullsUp() {
        //池 5 人，A 名额 quota=3 但只有 2 人过资格→actual=2 名额作废，不向下提人
        GradeNode root = GradeNode.rule("rank", List.of(
                ratioBranch("0.6", "{rank}<=2", GradeNode.leaf("A")),
                restBranch(GradeNode.leaf("C"))));
        var c = ctx(envelope("1", root), crowd(5).toArray(RosterGradeContext.Member[]::new));
        engine.derive(c);
        EngineOutput.QuotaRow qr = c.getMembers().get(0).getOutput().getGrade().getQuotaRows().get(0);
        assertEquals(3, qr.getQuota());
        assertEquals(2, qr.getActual());
        //第 3 名合格但无名额（不凑档），落兜底
        assertEquals("C", grades(c).get("u003"));
    }

    @Test
    void singlePersonSegmentRatioRoundsToZero() {
        //单人段 ratio 0.1→HALF_UP=0 名额，rest 承接
        GradeNode root = GradeNode.rule("rank", List.of(
                ratioBranch("0.1", GradeNode.leaf("A")),
                restBranch(GradeNode.leaf("C"))));
        var c = ctx(envelope("1", root), member("solo", "80"));
        assertEquals("C", run(c, "solo").getFinalGrade());
        //R43：rest 兜底同样出账（段台账按档列全）；A 名额 ratio 名额 0 在前，rest 行无名额上限
        List<EngineOutput.QuotaRow> rows =
                c.getMembers().get(0).getOutput().getGrade().getQuotaRows();
        assertEquals(2, rows.size());
        assertEquals("ratio", rows.get(0).getSlotType());
        assertEquals(0, rows.get(0).getQuota());
        assertEquals("rest", rows.get(1).getSlotType());
        assertEquals("C", rows.get(1).getGradeKey());
        assertNull(rows.get(1).getQuota());
        assertEquals(1, rows.get(1).getActual());
    }

    @Test
    void quotaBasePoolCountsPoolHead() {
        //score [80,+∞)→rank(pool) ratio 0.5；4 人入池→2 A（roster 基数会算 5）
        GradeNode rankPool = GradeNode.rule("rank", List.of(
                ratioBranch("0.5", GradeNode.leaf("A")),
                restBranch(GradeNode.leaf("B"))));
        rankPool.setQuotaBase("pool");
        GradeNode root = GradeNode.rule("score", List.of(
                scoreBranch(null, "80", GradeNode.leaf("C")),
                scoreBranch("80", null, rankPool)));
        var c = ctx(envelope("1", root),
                member("a", "95"), member("b", "90"), member("c", "85"), member("d", "80"),
                member("e", "70"));
        engine.derive(c);
        Map<String, String> g = grades(c);
        assertEquals("A", g.get("a"));
        assertEquals("A", g.get("b"));
        assertEquals("B", g.get("c"));
        assertEquals("B", g.get("d"));
        assertEquals("C", g.get("e"));
    }

    /*--------------------------------- 条件归类/嵌套 ---------------------------------*/

    @Test
    void conditionFirstMatchAndNestedTree_03() {
        //03 黄金值：condition 先劈 ACCOUNT_FRAUD 直定 D；其余 score <70 D、≥70 rank 30% A+rest C
        GradeNode rankPool = GradeNode.rule("rank", List.of(
                ratioBranch("0.3", GradeNode.leaf("A")),
                restBranch(GradeNode.leaf("C"))));
        GradeNode scoreNode = GradeNode.rule("score", List.of(
                scoreBranch(null, "70", GradeNode.leaf("D")),
                scoreBranch("70", null, rankPool)));
        GradeNode root = GradeNode.rule("condition", List.of(
                condBranch("has_event('ACCOUNT_FRAUD')", GradeNode.leaf("D")),
                condBranch("1 == 1", scoreNode)));
        var ms = crowd(10);
        punish(ms.get(0), "ACCOUNT_FRAUD");//第 1 名问责直定差
        var c = ctx(envelope("1", root), ms.toArray(RosterGradeContext.Member[]::new));
        engine.derive(c);
        Map<String, String> g = grades(c);
        assertEquals("D", g.get("u001"));//事件直定（高分也 D）
        //其余 9 人：≥70 的 9 人全在池（分数 99..91），quota=round(9×.3)=3
        assertEquals("A", g.get("u002"));
        assertEquals("A", g.get("u004"));
        assertEquals("C", g.get("u005"));
    }

    @Test
    void conditionExhaustedIsNotEntered() {
        //无条件兜底，不命中→不入档
        GradeNode root = GradeNode.rule("condition", List.of(
                condBranch("has_event('X')", GradeNode.leaf("A"))));
        var c = ctx(envelope("1", root), member("a", "50"));
        EngineOutput.GradeResult gr = run(c, "a");
        assertTrue(gr.isNotEntered());
        assertNull(gr.getFinalGrade());
    }

    @Test
    void rankInsideNestedRankIsGlobalR0() {
        //≥80 池由 R0 rank 1,2,4,5,6 组成（第 3 名 79 分落低档）；
        //A 名额 qualExpr {rank}<=5 quota 3：合格=R0 1,2,4,5，取 3；R0 rank5（池内第4）被压
        GradeNode rankPool = GradeNode.rule("rank", List.of(
                ratioBranch("0.5", "{rank}<=5", GradeNode.leaf("A")),
                restBranch(GradeNode.leaf("B"))));
        GradeNode root = GradeNode.rule("score", List.of(
                scoreBranch(null, "80", GradeNode.leaf("C")),
                scoreBranch("80", null, rankPool)));
        var c = ctx(envelope("1", root),
                //R0 排名：100,95,79(落低档),90?——显式构造保证名次
                member("r1", "100"), member("r2", "95"), member("r3", "79"),
                member("r4", "90"), member("r5", "88"), member("r6", "85"));
        engine.derive(c);
        Map<String, String> g = grades(c);
        //分数降序：r1=100,r2=95,r4=90,r5=88,r6=85 入池，r3=79 落 C 档
        assertEquals("A", g.get("r1"));
        assertEquals("A", g.get("r2"));
        assertEquals("A", g.get("r4"));
        assertEquals("B", g.get("r5"));//R0 rank=5 但池内第 4：{rank} 是全局排名，被压
        assertEquals("B", g.get("r6"));
        assertEquals("C", g.get("r3"));
    }

    /*--------------------------------- 排名/分段/参数 ---------------------------------*/

    @Test
    void competitionRankIs113() {
        GradeNode root = GradeNode.rule("rank", List.of(restBranch(GradeNode.leaf("C"))));
        var c = ctx(envelope("1", root),
                member("a", "90"), member("b", "90"), member("c", "80"));
        engine.derive(c);
        Map<String, Long> rank = new java.util.LinkedHashMap<>();
        c.getMembers().forEach(m -> rank.put(m.getPerson().getObjkey(),
                m.getOutput().getGrade().getRankNo()));
        assertEquals(1L, rank.get("a"));
        assertEquals(1L, rank.get("b"));
        assertEquals(3L, rank.get("c"));
    }

    @Test
    void segmentByOrgRunsIndependentPools() {
        GradeNode root = GradeNode.rule("rank", List.of(
                ratioBranch("0.2", GradeNode.leaf("A")),
                restBranch(GradeNode.leaf("C"))));
        GradeEnvelope env = envelope("2", root);
        //显式分段机构（人机构=段机构自身，子树成员集含自身）
        env.setSegmentOrgs(List.of(segment("org1", "org1"), segment("org2", "org2")));
        var c = ctx(env,
                member("o1a", "90", "org1", null), member("o1b", "80", "org1", null),
                member("o1c", "70", "org1", null), member("o1d", "60", "org1", null),
                member("o1e", "50", "org1", null),
                member("o2a", "40", "org2", null), member("o2b", "30", "org2", null),
                member("o2c", "20", "org2", null), member("o2d", "10", "org2", null),
                member("o2e", "9", "org2", null));
        engine.derive(c);
        Map<String, String> g = grades(c);
        assertEquals("A", g.get("o1a"));
        assertEquals("A", g.get("o2a"));
        assertEquals(5, c.getMembers().get(0).getOutput().getGrade().getRosterSize());
        assertEquals("org1", c.getMembers().get(0).getOutput().getSegmentKey());
    }

    @Test
    void segmentByOrgSubtreeRollsUpAndRejectsOutsider() {
        //人挂在科室（段机构子级）→上卷到单位段；不在任何段→中文报错
        GradeNode root = GradeNode.rule("rank", List.of(restBranch(GradeNode.leaf("C"))));
        GradeEnvelope env = envelope("2", root);
        env.setSegmentOrgs(List.of(segment("org1", "org1", "org1", "org1_d1", "org1_d2")));
        var ok = ctx(env, member("a", "90", "org1_d1", null), member("b", "80", "org1_d2", null));
        engine.derive(ok);
        assertEquals("org1", ok.getMembers().get(0).getOutput().getSegmentKey());
        assertEquals(2, ok.getMembers().get(0).getOutput().getGrade().getRosterSize());

        var bad = ctx(env, member("x", "90", "org9", null));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> engine.derive(bad));
        assertTrue(ex.getMessage().contains("x"));
        assertTrue(ex.getMessage().contains("分段机构"));
    }

    private org.farm2.perf.engine.model.grade.GradeSegmentOrg segment(String id, String... memberIds) {
        org.farm2.perf.engine.model.grade.GradeSegmentOrg s =
                new org.farm2.perf.engine.model.grade.GradeSegmentOrg();
        s.setId(id);
        s.setName(id);
        s.setTreecode("/" + id + "/");
        s.setMemberOrgIds(new java.util.HashSet<>(List.of(memberIds)));
        return s;
    }

    @Test
    void missingSegmentAttrThrowsWithNames() {
        GradeNode root = GradeNode.rule("rank", List.of(restBranch(GradeNode.leaf("C"))));
        var c = ctx(envelope("2", root),
                member("张三", "90", null, null), member("李四", "80", "org1", null));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> engine.derive(c));
        assertTrue(ex.getMessage().contains("张三"));
        assertTrue(ex.getMessage().contains("机构"));
    }

    /*--------------------------------- 事件降级双值/非 R0/幂等 ---------------------------------*/

    @Test
    void gradeByScoreOnlySuppressesEventFunctions() {
        //17 号形态：condition event_count 直定淘汰；双值=事件前 PASS、事件后 ELIM
        GradeNode root = GradeNode.rule("condition", List.of(
                condBranch("event_count('DISCIPLINE') >= 1", GradeNode.leaf("ELIM")),
                condBranch("1 == 1", GradeNode.leaf("PASS"))));
        var c = ctx(envelope("1", root), member("a", "50"), member("b", "60"));
        punish(c.getMembers().get(0), "DISCIPLINE");
        engine.derive(c);
        EngineOutput.GradeResult ga = c.getMembers().get(0).getOutput().getGrade();
        EngineOutput.GradeResult gb = c.getMembers().get(1).getOutput().getGrade();
        assertEquals("ELIM", ga.getFinalGrade());
        assertEquals("PASS", ga.getGradeByScoreOnly());
        assertEquals("PASS", gb.getFinalGrade());
        assertEquals("PASS", gb.getGradeByScoreOnly());
    }

    @Test
    void nonR0PeopleGetNoGrade() {
        GradeNode root = GradeNode.rule("rank", List.of(restBranch(GradeNode.leaf("C"))));
        var exempt = member("e1", "90");
        exempt.getPerson().setExempttype("1");
        var resigned = member("r1", "90");
        resigned.getPerson().setResigned(true);
        var pending = member("p1", null);
        pending.getOutput().setComputable(false);
        pending.getOutput().setPendingReason("NO_VOTE");
        var c = ctx(envelope("1", root), exempt, resigned, pending, member("ok", "80"));
        engine.derive(c);
        assertNull(c.getMembers().get(0).getOutput().getGrade());
        assertNull(c.getMembers().get(1).getOutput().getGrade());
        assertNull(c.getMembers().get(2).getOutput().getGrade());
        assertEquals("C", c.getMembers().get(3).getOutput().getGrade().getFinalGrade());
        assertFalse(c.getMembers().get(3).getOutput().getGrade().isNotEntered());
    }

    @Test
    void ratioZeroKeepsStructuredEvidenceAndRestPath() {
        GradeNode root = GradeNode.rule("rank", List.of(
                ratioBranch("0.1", GradeNode.leaf("A")),
                ratioBranch("0.1", GradeNode.leaf("B")),
                restBranch(GradeNode.leaf("C"))));
        var c = ctx(envelope("1", root), member("a", "90"), member("b", "80"));

        EngineOutput.GradeResult result = run(c, "a");
        List<EngineOutput.TimelineStep> zeroSteps = result.getTimeline().stream()
                .filter(s -> "RATIO_ZERO".equals(s.getAction())).toList();
        assertEquals(2, zeroSteps.size());
        assertEquals("A", zeroSteps.get(0).getQuotaEvidence().getGradeKey());
        assertEquals(0, new BigDecimal("0.1").compareTo(zeroSteps.get(0).getQuotaEvidence().getRatio()));
        assertEquals(Integer.valueOf(2), zeroSteps.get(0).getQuotaEvidence().getBase());
        assertEquals("HALF_UP", zeroSteps.get(0).getQuotaEvidence().getRounding());
        assertEquals(Integer.valueOf(0), zeroSteps.get(0).getQuotaEvidence().getQuota());
        assertEquals("C", result.getFinalGrade());
        assertEquals("ENTER", result.getTimeline().get(result.getTimeline().size() - 1).getAction());
        assertEquals(2, result.getQuotaRows().stream().filter(r -> r.getQuota() != null && r.getQuota() == 0).count());
    }

    @Test
    void idempotentTwoRunsEqual() {
        GradeNode root = GradeNode.rule("rank", List.of(
                ratioBranch("0.3", GradeNode.leaf("A")),
                restBranch(GradeNode.leaf("C"))));
        var c1 = ctx(envelope("1", root), crowd(10).toArray(RosterGradeContext.Member[]::new));
        var c2 = ctx(envelope("1", root), crowd(10).toArray(RosterGradeContext.Member[]::new));
        engine.derive(c1);
        engine.derive(c2);
        for (int i = 0; i < 10; i++) {
            var g1 = c1.getMembers().get(i).getOutput().getGrade();
            var g2 = c2.getMembers().get(i).getOutput().getGrade();
            assertEquals(g1.getFinalGrade(), g2.getFinalGrade());
            assertEquals(g1.getRankNo(), g2.getRankNo());
            assertEquals(g1.getTimeline().size(), g2.getTimeline().size());
        }
    }

    /**
     * M1 善后：引擎实例被 Spring 单例长持时，并发 derive 不得共享请求状态。
     * 段 ID（segA/segB）与人机构 ID（deptA1/deptB1）故意不同名——旧实现的实例字段 Map
     * 被他线程 clear 后，segmentKey 会错误回落到裸机构 ID（同机构池被拆碎、名额排名全错）。
     */
    @Test
    void concurrentDeriveOnSharedEngineHasNoCrossContextPollution() throws Exception {
        int threads = 8;
        int rounds = 50;
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(threads);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            final boolean even = t % 2 == 0;
            futures.add(pool.submit(() -> {
                start.await();
                for (int r = 0; r < rounds; r++) {
                    RosterGradeContext c = even ? segContext("A", 6) : segContext("B", 5);
                    engine.derive(c);
                    String expectSeg = even ? "segA" : "segB";
                    for (RosterGradeContext.Member m : c.getMembers()) {
                        assertEquals(expectSeg, m.getOutput().getSegmentKey(),
                                "并发 derive 串段：人=" + m.getPerson().getObjkey());
                        assertNotNull(m.getOutput().getGrade());
                    }
                }
                return null;
            }));
        }
        start.countDown();
        for (java.util.concurrent.Future<?> f : futures) {
            f.get();//任一断言/异常在此抛出
        }
        pool.shutdown();
    }

    /** 分段方案：段机构 segX 含成员机构 deptX1/deptX2（与段 ID 不同名），n 人挂 deptX1 */
    private RosterGradeContext segContext(String tag, int n) {
        GradeNode root = GradeNode.rule("rank", List.of(
                ratioBranch("0.2", GradeNode.leaf("A")),
                restBranch(GradeNode.leaf("C"))));
        GradeEnvelope env = envelope("2", root);
        env.setSegmentOrgs(List.of(segment("seg" + tag, "dept" + tag + "1", "dept" + tag + "2")));
        List<RosterGradeContext.Member> ms = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            ms.add(member(tag.toLowerCase() + i, String.valueOf(100 - i), "dept" + tag + "1", null));
        }
        return ctx(env, ms.toArray(RosterGradeContext.Member[]::new));
    }

    private Map<String, String> grades(RosterGradeContext c) {
        Map<String, String> map = new java.util.LinkedHashMap<>();
        c.getMembers().forEach(m -> map.put(m.getPerson().getObjkey(),
                m.getOutput().getGrade() == null ? null : m.getOutput().getGrade().getFinalGrade()));
        return map;
    }
}
