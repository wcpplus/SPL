package org.farm2.perf.engine.grade;

import org.farm2.perf.engine.PerfEngines;
import org.farm2.perf.engine.PerfParamResolver;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.grade.GradeBranch;
import org.farm2.perf.engine.model.grade.GradeEnvelope;
import org.farm2.perf.engine.model.grade.GradeNode;
import org.farm2.perf.engine.model.grade.GradeSlot;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 分档树定档引擎（P3-F4，详设 §11.2）。纯函数：零 DAO/零 Spring/零当前时间，
 * 同输入两次结果逐位相等（并列边界的次级序=objkey 升序）。
 *
 * <ul>
 *   <li>R0 冻结：computable 且非免考/离职全员；按 distScope 分段（1 全体/2 机构/
 *       3 岗位/4 机构×岗位），缺分段属性整体中文报错（只卡 R0 候选人）；</li>
 *   <li>段内按 4 位总分降序竞赛排名（同分并列 1,1,3；R42 统一界面分），{rank} 永指 R0；</li>
 *   <li>assign 递归：leaf 定档 / score 区间[lo,hi)分流（留口=不入档）/ condition 首匹配 /
 *       rank 名额（ratio 名额按信封 rounding.quota 独立取整：HALF_UP 默认/CEILING/FLOOR、
 *       qualExpr 跳过下流、边界同分 TIED_OVERFLOW
 *       宁超不斩；last 倒序取 n、边界同分 TIED_LAST 全降；rest 兜底；不凑档）；</li>
 *   <li>gradeByScoreOnly：__events 置空完整重跑（R6 事件降级双值；⑥组公式中事件造成的
 *       扣分已折进 node.total，不在双跑还原范围）。</li>
 * </ul>
 *
 * @author farm2-perf
 */
public class PerfGradeEngine {

    /** 免考类型值：null/空/"0"=正常参评 */
    private static final Set<String> ACTIVE_EXEMPT = Set.of("", "0");

    public void derive(RosterGradeContext ctx) {
        GradeEnvelope envelope = ctx.getEnvelope();
        if (envelope == null || envelope.getRoots() == null || envelope.getRoots().isEmpty()) {
            return;
        }
        List<RosterGradeContext.Member> r0 = new ArrayList<>();
        for (RosterGradeContext.Member m : ctx.getMembers() == null ? List.<RosterGradeContext.Member>of() : ctx.getMembers()) {
            if (inR0(m)) {
                r0.add(m);
            }
        }
        if (r0.isEmpty()) {
            return;
        }
        //请求级状态（M1 善后：引擎无状态、可并发复用——禁止挂实例字段，并发 derive 会互相污染分段）
        Map<String, String> segmentOrgByPerson = new HashMap<>();
        checkSegmentAttrs(r0, envelope, segmentOrgByPerson);

        //参数在 Member 进入条件环境时逐人解析，禁止段级公共值串人。
        //分段（TreeMap=段键自然序，确定性）
        final Map<String, String> segMap = segmentOrgByPerson;
        Map<String, List<RosterGradeContext.Member>> segments = new TreeMap<>();
        for (RosterGradeContext.Member m : r0) {
            segments.computeIfAbsent(segmentKey(m.getPerson(), envelope.getDistScope(), segMap),
                    k -> new ArrayList<>()).add(m);
        }
        for (Map.Entry<String, List<RosterGradeContext.Member>> seg : segments.entrySet()) {
            runSegment(seg.getKey(), seg.getValue(), envelope, ctx.getScheme());
        }
    }

    /*--------------------------------- 段级运行 ---------------------------------*/

    private void runSegment(String segmentKey, List<RosterGradeContext.Member> roster,
                            GradeEnvelope envelope, Scheme scheme) {
        int rosterSize = roster.size();
        //R0 排序：4 位总分降序、objkey 升序（幂等次级键）
        List<RosterGradeContext.Member> ordered = new ArrayList<>(roster);
        ordered.sort(Comparator
                .comparing((RosterGradeContext.Member m) -> m.getOutput().getTotalScore()).reversed()
                .thenComparing(m -> m.getPerson().getObjkey()));
        Map<String, Long> rankByKey = new LinkedHashMap<>();
        for (int i = 0; i < ordered.size(); ) {
            int j = i + 1;
            while (j < ordered.size()
                    && ordered.get(j).getOutput().getTotalScore().compareTo(
                    ordered.get(i).getOutput().getTotalScore()) == 0) {
                j++;
            }
            for (int k = i; k < j; k++) {
                rankByKey.put(ordered.get(k).getPerson().getObjkey(), (long) (i + 1));
            }
            i = j;
        }

        RoundingMode quotaMode = RoundingMode.valueOf(
                envelope.getQuotaRounding() == null ? "HALF_UP" : envelope.getQuotaRounding());
        SegmentRun real = new SegmentRun(ordered, rankByKey, rosterSize, envelope, scheme, false, quotaMode);
        SegmentRun scoreOnly = new SegmentRun(ordered, rankByKey, rosterSize, envelope, scheme, true, quotaMode);
        List<RosterGradeContext.Member> carried = ordered;
        List<RosterGradeContext.Member> carriedScore = ordered;
        for (int r = 0; r < envelope.getRoots().size(); r++) {
            GradeNode root = envelope.getRoots().get(r);
            List<String> rootPath = List.of("根规则#" + (r + 1) + " " + GradeLabels.rule(root.getType()));
            carried = real.enter(root, carried, rootPath);
            carriedScore = scoreOnly.enter(root, carriedScore, rootPath);
        }
        //最终未承接=不入档（notEnteredPath=各层冒泡时记下的最深路径）
        for (RosterGradeContext.Member m : ordered) {
            PersonAssign a = real.assign(m);
            PersonAssign as = scoreOnly.assign(m);
            EngineOutput.GradeResult gr = new EngineOutput.GradeResult();
            gr.setRankNo(rankByKey.get(m.getPerson().getObjkey()));
            gr.setRosterSize(rosterSize);
            gr.setTimeline(List.copyOf(a.timeline));
            gr.setQuotaRows(List.copyOf(real.quotaRows));
            gr.setGradeByScoreOnly(as.grade);
            boolean unhandled = carried.contains(m);
            if (!unhandled && a.grade != null) {
                gr.setFinalGrade(a.grade);
            } else {
                gr.setFinalGrade(null);
                gr.setNotEntered(true);
                gr.setNotEnteredPath(a.pendingPath == null ? List.of("分档树未承接") : List.copyOf(a.pendingPath));
            }
            m.getOutput().setSegmentKey(segmentKey);
            m.getOutput().setGrade(gr);
        }
    }

    /** 段内一次完整跑树（真实/scoreOnly 各一个实例） */
    private final class SegmentRun {
        private final List<RosterGradeContext.Member> ordered;
        private final Map<String, Long> rankByKey;
        private final int rosterSize;
        private final GradeEnvelope envelope;
        private final Scheme scheme;
        private final boolean scoreOnly;
        private final Map<String, PersonAssign> assigns = new LinkedHashMap<>();
        private final List<EngineOutput.QuotaRow> quotaRows = new ArrayList<>();
        private final Map<String, Map<String, Object>> envCache = new LinkedHashMap<>();
        /**R43：比例名额取整模式（信封 rounding.quota；默认四舍五入）*/
        private final RoundingMode quotaMode;

        private SegmentRun(List<RosterGradeContext.Member> ordered, Map<String, Long> rankByKey,
                           int rosterSize, GradeEnvelope envelope,
                           Scheme scheme, boolean scoreOnly,
                           RoundingMode quotaMode) {
            this.ordered = ordered;
            this.rankByKey = rankByKey;
            this.rosterSize = rosterSize;
            this.envelope = envelope;
            this.scheme = scheme;
            this.scoreOnly = scoreOnly;
            this.quotaMode = quotaMode;
        }

        private PersonAssign assign(RosterGradeContext.Member m) {
            return assigns.computeIfAbsent(m.getPerson().getObjkey(), k -> new PersonAssign());
        }

        private Map<String, Object> env(RosterGradeContext.Member m) {
            return envCache.computeIfAbsent(m.getPerson().getObjkey(), k -> {
                Map<String, BigDecimal> numericParams = PerfParamResolver
                        .resolve(scheme, m.getParamValues(), null).values();
                return GradeExprEnv.build(m, rankByKey.get(k), rosterSize, numericParams, scoreOnly);
            });
        }

        /** 未承接者记最深路径（被后续叶承接时清空）；根循环最终仍在 carried 中=notEntered */
        private void markUnhandled(List<RosterGradeContext.Member> people, List<String> path, String reason) {
            for (RosterGradeContext.Member m : people) {
                PersonAssign a = assign(m);
                if (a.grade == null) {
                    List<String> p = new ArrayList<>(path);
                    p.add(reason);
                    a.pendingPath = p;
                }
            }
        }

        /**
         * 递归分配。返回本层未承接者（区间缺口/条件穷尽/名额无兜底/嵌套未承接）；
         * 根层多根时未承接者流入下一根。
         */
        List<RosterGradeContext.Member> enter(GradeNode node, List<RosterGradeContext.Member> people,
                                              List<String> path) {
            if (people.isEmpty()) {
                return List.of();
            }
            if (node.isLeaf()) {
                for (RosterGradeContext.Member m : people) {
                    PersonAssign a = assign(m);
                    a.grade = node.getGradeKey();
                    a.pendingPath = null;
                    a.timeline.add(step(GradeLabels.join(path), "ENTER", node.getGradeKey(), null));
                }
                return List.of();
            }
            List<RosterGradeContext.Member> unhandled = new ArrayList<>();
            List<GradeBranch> branches = node.getChildren();
            if ("score".equals(node.getType())) {
                List<RosterGradeContext.Member> remaining = new ArrayList<>(people);
                for (int i = 0; i < branches.size(); i++) {
                    GradeBranch b = branches.get(i);
                    List<RosterGradeContext.Member> hit = new ArrayList<>();
                    for (RosterGradeContext.Member m : remaining) {
                        if (inRange(score(m), b)) {
                            hit.add(m);
                        }
                    }
                    remaining.removeAll(hit);
                    unhandled.addAll(enter(b.getNode(), hit,
                            with(path, GradeLabels.branch(b, i + 1, b.getNode()))));
                }
                markUnhandled(remaining, path, "总分未落入任何分数区间");
                unhandled.addAll(remaining);
            } else if ("condition".equals(node.getType())) {
                Map<GradeBranch, List<RosterGradeContext.Member>> buckets = new LinkedHashMap<>();
                List<RosterGradeContext.Member> remaining = new ArrayList<>(people);
                for (int i = 0; i < branches.size(); i++) {
                    GradeBranch b = branches.get(i);
                    List<RosterGradeContext.Member> bucket = new ArrayList<>();
                    for (RosterGradeContext.Member m : new ArrayList<>(remaining)) {
                        if (evalBool(b.getExpr(), m, GradeLabels.join(path))) {
                            bucket.add(m);
                        }
                    }
                    bucket.forEach(remaining::remove);
                    if (!bucket.isEmpty()) {
                        buckets.put(b, bucket);
                    }
                }
                int bi = 0;
                for (GradeBranch b : branches) {
                    bi++;
                    List<RosterGradeContext.Member> bucket = buckets.get(b);
                    if (bucket != null) {
                        unhandled.addAll(enter(b.getNode(), bucket,
                                with(path, GradeLabels.branch(b, bi, b.getNode()))));
                    }
                }
                markUnhandled(remaining, path, "所有条件均不满足");
                unhandled.addAll(remaining);
            } else {
                unhandled.addAll(runRank(node, people, path));
            }
            return unhandled;
        }

        /*---------------- rank 池 ----------------*/

        private List<RosterGradeContext.Member> runRank(GradeNode node,
                                                        List<RosterGradeContext.Member> pool,
                                                        List<String> path) {
            int poolSize = pool.size();
            //remaining 保 R0 序（高分→低分；父层分流保持顺序）
            LinkedHashSet<RosterGradeContext.Member> remaining = new LinkedHashSet<>(pool);
            List<RosterGradeContext.Member> unhandled = new ArrayList<>();
            for (int bi = 0; bi < node.getChildren().size(); bi++) {
                GradeBranch b = node.getChildren().get(bi);
                GradeSlot slot = b.getSlot();
                List<String> bp = with(path, GradeLabels.branch(b, bi + 1, b.getNode()));
                if ("ratio".equals(slot.getType())) {
                    boolean poolBase = "pool".equals(node.getQuotaBase());
                    int base = poolBase ? poolSize : rosterSize;
                    BigDecimal ratio = resolveRatio(slot);
                    int quota = ratio.multiply(BigDecimal.valueOf(base))
                            .setScale(0, quotaMode).intValueExact();
                    //候选=剩余池中过资格者（按分从高到低=remaining 序）；不过者 QUAL_SKIP 留下
                    List<RosterGradeContext.Member> qualified = new ArrayList<>();
                    for (RosterGradeContext.Member m : new ArrayList<>(remaining)) {
                        if (qualOk(b, m, bp)) {
                            qualified.add(m);
                        } else {
                            assign(m).timeline.add(step(GradeLabels.join(bp), "QUAL_SKIP", null,
                                    "不满足名额资格，流入后续名额"));
                        }
                    }
                    List<RosterGradeContext.Member> selected = new ArrayList<>();
                    boolean tied = false;
                    if (quota > 0 && !qualified.isEmpty()) {
                        int head = Math.min(quota, qualified.size());
                        selected.addAll(qualified.subList(0, head));
                        for (RosterGradeContext.Member m : selected) {
                            assign(m).timeline.add(step(GradeLabels.join(bp), "RATIO_KEEP", null,
                                    "比例名额内入选（名额 " + quota + "/" + baseText(poolBase, base) + "）"));
                        }
                        if (qualified.size() > quota) {
                            BigDecimal cutoff = score(qualified.get(quota - 1));
                            for (int j = quota; j < qualified.size(); j++) {
                                RosterGradeContext.Member m = qualified.get(j);
                                if (score(m).compareTo(cutoff) == 0) {
                                    selected.add(m);
                                    tied = true;
                                    assign(m).timeline.add(step(GradeLabels.join(bp), "TIED_OVERFLOW", null,
                                            "与第 " + quota + " 名同分，并列保留（宁超不斩）"));
                                } else {
                                    assign(m).timeline.add(step(GradeLabels.join(bp), "RATIO_PRESS", null,
                                            "比例名额已满，压入后续名额"));
                                }
                            }
                        }
                    }
                    if (quota == 0) {
                        for (RosterGradeContext.Member m : qualified) {
                            EngineOutput.TimelineStep zero = step(GradeLabels.join(bp), "RATIO_ZERO", null,
                                    "比例名额取整后为 0，本档不取人，流入后续名额");
                            EngineOutput.QuotaEvidence evidence = new EngineOutput.QuotaEvidence();
                            evidence.setGradeKey(b.getNode() != null && b.getNode().isLeaf()
                                    ? b.getNode().getGradeKey() : null);
                            evidence.setRatio(ratio);
                            evidence.setBase(base);
                            evidence.setRounding(quotaMode.name());
                            evidence.setQuota(0);
                            zero.setQuotaEvidence(evidence);
                            assign(m).timeline.add(zero);
                        }
                    }
                    quotaRow(node, b, bp, "ratio", poolBase ? "pool" : "roster", quota, selected.size(), tied);
                    remaining.removeAll(selected);
                    unhandled.addAll(enter(b.getNode(), new ArrayList<>(selected), bp));
                } else if ("last".equals(slot.getType())) {
                    //倒序（低分→高分）找合格者
                    List<RosterGradeContext.Member> remList = new ArrayList<>(remaining);
                    List<RosterGradeContext.Member> qualAsc = new ArrayList<>();
                    for (int i = remList.size() - 1; i >= 0; i--) {
                        RosterGradeContext.Member m = remList.get(i);
                        if (qualOk(b, m, bp)) {
                            qualAsc.add(m);
                        } else {
                            assign(m).timeline.add(step(GradeLabels.join(bp), "QUAL_SKIP", null,
                                    "不满足末位名额资格，继续向前查找"));
                        }
                    }
                    List<RosterGradeContext.Member> picked = new ArrayList<>();
                    boolean tied = false;
                    int head = Math.min(slot.getN(), qualAsc.size());
                    picked.addAll(qualAsc.subList(0, head));
                    if (qualAsc.size() > slot.getN()) {
                        //边界同分：截断分以上（更高分方向）合格同分者全部降入（宁严勿漏）
                        BigDecimal cutoff = score(qualAsc.get(slot.getN() - 1));
                        for (int j = slot.getN(); j < qualAsc.size(); j++) {
                            RosterGradeContext.Member m = qualAsc.get(j);
                            if (score(m).compareTo(cutoff) == 0) {
                                picked.add(m);
                                tied = true;
                                assign(m).timeline.add(step(GradeLabels.join(bp), "TIED_LAST", null,
                                        "与末位边界同分，一并降入末位档（宁严勿漏）"));
                            } else {
                                break;
                            }
                        }
                    }
                    for (RosterGradeContext.Member m : picked) {
                        assign(m).timeline.add(step(GradeLabels.join(bp), "LAST_DROP", null,
                                "池内倒序末位 " + slot.getN() + " 名"));
                    }
                    //转回 R0 序
                    List<RosterGradeContext.Member> selected = remList.stream().filter(picked::contains).toList();
                    quotaRow(node, b, bp, "last", null, slot.getN(), selected.size(), tied);
                    remaining.removeAll(selected);
                    unhandled.addAll(enter(b.getNode(), new ArrayList<>(selected), bp));
                } else {
                    //rest 兜底（保存闸保证末位）：过资格者承接，不过者不入档
                    List<RosterGradeContext.Member> ok = new ArrayList<>();
                    for (RosterGradeContext.Member m : new ArrayList<>(remaining)) {
                        if (qualOk(b, m, bp)) {
                            ok.add(m);
                        } else {
                            assign(m).timeline.add(step(GradeLabels.join(bp), "QUAL_SKIP", null,
                                    "兜底名额资格不满足，分档树不再承接"));
                        }
                    }
                    remaining.clear();
                    unhandled.addAll(enter(b.getNode(), ok, bp));
                    //R43：兜底名额也出账（名额无上限，actual=承接人数）——段台账按档列全
                    quotaRow(node, b, bp, "rest", null, null, ok.size(), false);
                }
            }
            //无兜底或名额未取尽：剩余者不入档
            markUnhandled(new ArrayList<>(remaining), path, "排序名额未承接（无兜底名额或名额未满）");
            unhandled.addAll(remaining);
            return unhandled;
        }

        private boolean qualOk(GradeBranch b, RosterGradeContext.Member m, List<String> bp) {
            if (b.getQualExpr() == null || b.getQualExpr().isBlank()) {
                return true;
            }
            return evalBool(b.getQualExpr(), m, GradeLabels.join(bp));
        }

        private BigDecimal resolveRatio(GradeSlot slot) {
            return slot.getMaxRatio();
        }

        private void quotaRow(GradeNode node, GradeBranch b, List<String> bp,
                              String slotType, String quotaBase, Integer quota,
                              int actual, boolean tied) {
            EngineOutput.QuotaRow row = new EngineOutput.QuotaRow();
            row.setNodePath(GradeLabels.join(bp));
            row.setGradeKey(b.getNode() != null && b.getNode().isLeaf() ? b.getNode().getGradeKey() : null);
            row.setSlotType(slotType);
            row.setQuotaBase(quotaBase);
            row.setQuota(quota);
            row.setActual(actual);
            row.setTiedOverflow(tied);
            quotaRows.add(row);
        }

        private boolean evalBool(String expr, RosterGradeContext.Member m, String where) {
            Object r;
            try {
                r = PerfEngines.get().evaluate(expr, env(m));
            } catch (RuntimeException ex) {
                throw new RuntimeException("【" + m.getPerson().getObjkey() + "】" + where
                        + " 的条件表达式求值失败：" + ex.getMessage()
                        + "（片段：" + abbrev(expr) + "）", ex);
            }
            if (!(r instanceof Boolean b)) {
                throw new RuntimeException("【" + m.getPerson().getObjkey() + "】" + where
                        + " 的条件表达式须为真假判断（如 {rank}<=5、has_event('PUNISH')），实际得到："
                        + r + "（片段：" + abbrev(expr) + "）");
            }
            return b;
        }
    }

    /*--------------------------------- 辅助 ---------------------------------*/

    private static String abbrev(String expr) {
        String s = expr.strip();
        return s.length() <= 40 ? s : s.substring(0, 40) + "…";
    }

    private static String baseText(boolean poolBase, int base) {
        return (poolBase ? "池内" : "分段") + base + " 人";
    }

    private BigDecimal score(RosterGradeContext.Member m) {
        return m.getOutput().getTotalScore();
    }

    /** [lo,hi) 左闭右开；null 端=无界 */
    private boolean inRange(BigDecimal score, GradeBranch b) {
        if (b.getLo() != null && score.compareTo(b.getLo()) < 0) {
            return false;
        }
        return b.getHi() == null || score.compareTo(b.getHi()) < 0;
    }

    private static EngineOutput.TimelineStep step(String nodePath, String action,
                                                  String toGrade, String reason) {
        EngineOutput.TimelineStep s = new EngineOutput.TimelineStep();
        s.setNodePath(nodePath);
        s.setAction(action);
        s.setToGrade(toGrade);
        s.setReason(reason);
        return s;
    }

    private static List<String> with(List<String> path, String segment) {
        List<String> p = new ArrayList<>(path);
        p.add(segment);
        return p;
    }

    /** R0：可算分且非免考/离职（§2.2 R11） */
    private boolean inR0(RosterGradeContext.Member m) {
        EngineOutput out = m.getOutput();
        if (out == null || !out.isComputable() || out.getTotalScore() == null) {
            return false;
        }
        EngineInput.Person p = m.getPerson();
        if (p == null) {
            return false;
        }
        if (p.isResigned()) {
            return false;
        }
        return p.getExempttype() == null || ACTIVE_EXEMPT.contains(p.getExempttype().trim());
    }

    /**
     * 分段归属检查（只卡 R0 候选人；免考/离职/未出分者缺属性不阻断）：
     * distScope=2/4 时人机构必须落在某个勾选段机构子树内（service 层展开 memberOrgIds）；
     * distScope=3 只需岗位非空。同时回填 person→段机构映射供 segmentKey 使用。
     */
    private void checkSegmentAttrs(List<RosterGradeContext.Member> r0, GradeEnvelope envelope,
                                   Map<String, String> segmentOrgByPerson) {
        String distScope = envelope.getDistScope();
        if ("1".equals(distScope)) {
            return;
        }
        boolean needOrg = "2".equals(distScope) || "4".equals(distScope);
        boolean needPost = "3".equals(distScope) || "4".equals(distScope);
        List<org.farm2.perf.engine.model.grade.GradeSegmentOrg> segs =
                needOrg ? envelope.getSegmentOrgs() : List.of();
        List<String> missing = new ArrayList<>();
        for (RosterGradeContext.Member m : r0) {
            EngineInput.Person p = m.getPerson();
            List<String> lack = new ArrayList<>();
            String segId = null;
            if (needOrg) {
                if (p.getOrgid() == null || p.getOrgid().isBlank()) {
                    lack.add("机构");
                } else {
                    for (org.farm2.perf.engine.model.grade.GradeSegmentOrg seg : segs) {
                        if (seg.getMemberOrgIds() != null && seg.getMemberOrgIds().contains(p.getOrgid())) {
                            segId = seg.getId();
                            break;
                        }
                    }
                    if (segId == null) {
                        lack.add("机构不属于任何分段机构");
                    }
                }
            }
            if (needPost && (p.getPostid() == null || p.getPostid().isBlank())) {
                lack.add("岗位");
            }
            if (!lack.isEmpty()) {
                missing.add(p.getObjkey() + "（" + String.join("/", lack) + "）");
            } else if (segId != null) {
                segmentOrgByPerson.put(p.getObjkey(), segId);
            }
        }
        if (!missing.isEmpty()) {
            throw new RuntimeException("以下参评人员无法按分布范围分段，请在测试被评人档案调整"
                    + "（机构须属于所勾选的某个分段机构" + (needPost ? "、岗位必填" : "") + "）："
                    + String.join("、", missing));
        }
    }

    /**
     * 段键（person.objkey → 所属段机构 ID 的映射由本次 derive 的 checkSegmentAttrs 产出，
     * 请求级传入；仅 distScope=2/4 使用）。
     */
    private String segmentKey(EngineInput.Person p, String distScope,
                              Map<String, String> segmentOrgByPerson) {
        return switch (distScope) {
            case "2" -> segmentOrgByPerson.getOrDefault(p.getObjkey(), p.getOrgid());
            case "3" -> p.getPostid();
            case "4" -> segmentOrgByPerson.getOrDefault(p.getObjkey(), p.getOrgid())
                    + "|" + p.getPostid();
            default -> "ALL";
        };
    }

    /** 单人本次跑树的临时态 */
    private static final class PersonAssign {
        private String grade;
        private List<String> pendingPath;
        private final List<EngineOutput.TimelineStep> timeline = new ArrayList<>();
    }
}
