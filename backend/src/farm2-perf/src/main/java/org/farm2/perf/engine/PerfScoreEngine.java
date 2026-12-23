package org.farm2.perf.engine;

import org.farm2.perf.engine.aggr.BigDecimalMath;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.Vote;
import org.farm2.perf.engine.score.GroupTreeEvaluator;
import org.farm2.perf.engine.model.CalcTrace;
import org.farm2.perf.engine.score.ItemScoreEvaluator;
import org.farm2.perf.engine.score.SharedCompleteness;
import org.farm2.perf.engine.score.TraceCollector;
import org.farm2.perf.engine.score.TraceTexts;
import org.farm2.perf.engine.score.UnitAggregator;
import org.farm2.perf.engine.score.VetoExecutor;

import java.math.BigDecimal;
import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 绩效算分主引擎（P3 九步①~⑧；⑦VETO+双线封顶+clamp 随 F3 落地、⑨等次在 F4）。
 * 纯函数：零 DAO/零 Spring/零当前时间；同输入两次输出逐位相等。
 *
 * @author farm2-perf
 */
public class PerfScoreEngine {

    private final ItemScoreEvaluator itemEvaluator = new ItemScoreEvaluator();
    private final UnitAggregator unitAggregator = new UnitAggregator();

    public EngineOutput evaluate(EngineInput input) {
        Scheme scheme = input.getScheme();
        fillIndexes(scheme);

        EngineOutput out = new EngineOutput();
        out.setPersonKey(input.getPerson() == null ? null : input.getPerson().getObjkey());
        //分段键由 F4 derive 按 distScope 计算；F2 只算分，统一 ALL（不定档）
        out.setSegmentKey("ALL");
        out.setWarnings(new ArrayList<>());
        out.setVetoFlags(new ArrayList<>());
        out.setItemScores(new ArrayList<>());
        out.setTicketScores(new ArrayList<>());

        BigDecimal coef = input.getPerson() == null || input.getPerson().getCoef() == null
                ? BigDecimal.ONE : input.getPerson().getCoef();

        //数值参数预处理（zero/block）
        PerfParamResolver.Result pr = PerfParamResolver.resolve(scheme, input.getParamValues(), out.getWarnings());
        Map<String, BigDecimal> params = pr.values();

        //R47：算分留痕收集器（试算开、正式批算关；关闭时内部全短路零构串）
        TraceCollector tc = new TraceCollector(input.isTraceEnabled());
        //④票分：unitId → 票分列表；同时收集项分明细（seq=票在其单元内序号，R26 树形明细按票归属挂载）
        Map<String, List<BigDecimal>> ticketsByUnit = new LinkedHashMap<>();
        Map<String, Integer> voteSeqByUnit = new LinkedHashMap<>();
        for (Vote vote : input.getVotes() == null ? List.<Vote>of() : input.getVotes()) {
            Scheme.Group group = scheme.groupById.get(vote.getGroupId());
            if (group == null) {
                continue;
            }
            //F7-S2：共评组（4）不走老票/单元链路（合成票在下方独立预求值）
            if ("4".equals(group.getGrouptype())) {
                continue;
            }
            int seq = voteSeqByUnit.merge(vote.getUnitId(), 1, Integer::sum) - 1;
            List<Scheme.Gitem> gitems = scheme.gitemsByGroup.getOrDefault(group.getId(), List.of());
            ItemScoreEvaluator.Result itemResult =
                    itemEvaluator.evaluateGroupVote(scheme, group, vote, params, coef, tc, seq);

            //项分明细
            itemResult.itemScore().forEach((gid, score) -> {
                EngineOutput.ItemScoreDetail d = new EngineOutput.ItemScoreDetail();
                d.setGroupId(group.getId());
                d.setUnitId(vote.getUnitId());
                d.setSeq(seq);
                d.setGitemId(gid);
                d.setIndkey(itemResult.indkeyByGitem().get(gid));
                //引擎边界统一取整 4 位（与组分/总分同口径，防长小数进明细树）
                BigDecimal rounded = BigDecimalMath.boundary(score);
                d.setScore(rounded);
                out.getItemScores().add(d);
                //R47：取整步骤追加到指标项留痕（值已在 4 位内则不产生噪音步骤）
                if (score != null && rounded != null && score.compareTo(rounded) != 0) {
                    CalcTrace it = tc.itemTrace(vote.getUnitId(), seq, gid);
                    if (it != null) {
                        it.getSteps().add(TraceTexts.step("round",
                                "四位小数取整（四舍五入）：" + score.toPlainString()
                                        + " → " + rounded.toPlainString(), score, rounded));
                        it.setScore(rounded);
                    }
                }
            });

            //P4-F0：票内汇总配置在单元上（ITEMAGG/FORMULAITEM 从组下沉）；单元缺失=坏票跳过
            Scheme.Unit voteUnit = scheme.getUnits() == null ? null
                    : scheme.getUnits().stream()
                        .filter(u -> u.getId().equals(vote.getUnitId())).findFirst().orElse(null);
            if (voteUnit == null) {
                continue;
            }
            BigDecimal ticket = unitAggregator.ticketScore(voteUnit, gitems, itemResult, params, coef,
                    out.getWarnings(), tc, seq);
            if (ticket != null) {
                ticketsByUnit.computeIfAbsent(vote.getUnitId(), k -> new ArrayList<>()).add(ticket);
                EngineOutput.TicketScoreDetail td = new EngineOutput.TicketScoreDetail();
                td.setUnitId(vote.getUnitId());
                td.setSeq(seq);
                td.setRaterKey(vote.getRaterKey());
                BigDecimal rounded = BigDecimalMath.boundary(ticket);
                td.setScore(rounded);
                out.getTicketScores().add(td);
                //R47：票分取整步骤
                if (ticket.compareTo(rounded) != 0) {
                    CalcTrace tt = tc.ticketTrace(vote.getUnitId(), seq);
                    if (tt != null) {
                        tt.getSteps().add(TraceTexts.step("round",
                                "四位小数取整（四舍五入）：" + ticket.toPlainString()
                                        + " → " + rounded.toPlainString(), ticket, rounded));
                        tt.setScore(rounded);
                    }
                }
            }
        }

        //⑤单元分
        Map<String, EngineOutput.UnitScore> unitScoreById = new LinkedHashMap<>();
        Map<String, EngineOutput.UnitScore> unitScores = new LinkedHashMap<>();
        for (Scheme.Unit unit : scheme.getUnits()) {
            Scheme.Group owner = scheme.groupById.get(unit.getGroupId());
            //F7-S2：共评组的"评价人"是通道不是评分单元，不产单元分（其单元仅承载窗口/宇宙配置）
            if (owner != null && "4".equals(owner.getGrouptype())) {
                continue;
            }
            List<BigDecimal> ticketScores = ticketsByUnit.getOrDefault(unit.getId(), List.of());
            if (unit.isSkipped()) {
                continue;
            }
            if (ticketScores.isEmpty()) {
                EngineOutput.UnitScore us = new EngineOutput.UnitScore();
                us.setVoterCount(0);
                //纯收集组（挂接全部无计分值）本就不出分——良性归因，不标"无有效样本"（2026-11-04 真机）
                us.setPendingReason(hasScorableItem(scheme, unit.getGroupId()) ? "NO_VOTE" : "NO_SCORABLE");
                unitScoreById.put(unit.getId(), us);
                unitScores.put(key(owner, unit), us);
                continue;
            }
            EngineOutput.UnitScore us = unitAggregator.aggregate(unit, owner, ticketScores, tc);
            unitScoreById.put(unit.getId(), us);
            unitScores.put(key(owner, unit), us);
            //缺值矩阵（§9）：trimmean 票数≤2n 降级 avg → warning 显影
            if (us.isTrimmedFallback()) {
                warn(out, "TRIMMEAN_FALLBACK",
                        "单元「" + unit.getName() + "」票数不足去掉数×2，trimmean 已降级为算术平均");
            }
        }
        out.setUnitScores(unitScores);

        //F7-S2 共评组（4）：合成票归一→项分预求值→N20 完整性预检查。不产票分/单元分，
        //组树 case 4 直接消费这里的项分结果；无票的 4 型组同样过闸（按全缺判 INCOMPLETE_SHARED）。
        List<Vote> sharedVotes = new SharedTicketNormalizer(scheme)
                .normalize(input.getSharedTickets());
        Map<String, ItemScoreEvaluator.Result> sharedItemResults = new LinkedHashMap<>();
        Map<String, SharedCompleteness.Result> sharedCompleteness = new LinkedHashMap<>();
        List<Scheme.Group> sharedGroups = scheme.getGroups() == null ? List.of()
                : scheme.getGroups().stream().filter(g -> "4".equals(g.getGrouptype())).toList();
        for (Vote sv : sharedVotes) {
            Scheme.Group g = scheme.groupById.get(sv.getGroupId());
            if (g == null) {
                continue;
            }
            List<Scheme.Gitem> gitems = scheme.gitemsByGroup.getOrDefault(g.getId(), List.of());
            ItemScoreEvaluator.Result itemResult =
                    itemEvaluator.evaluateGroupVote(scheme, g, sv, params, coef, tc, 0);
            sharedItemResults.put(g.getId(), itemResult);
            //F7-S2：共评留痕 unitId=NONE，缺组归属时才补当前组；已有归属不能被后续共评组覆盖，
            //否则多共评组连续求值时，前组指标留痕会被后组抢走并在试算子树过滤时丢失
            for (CalcTrace ct : tc.listByUnit(SharedTicketNormalizer.SHARED_UNIT_ID)) {
                if (ct.getGroupId() == null) {
                    ct.setGroupId(g.getId());
                }
            }
            //项分明细：共评票 unitId=NONE、seq=0，试算树按组归属挂载
            itemResult.itemScore().forEach((gid, score) -> {
                EngineOutput.ItemScoreDetail d = new EngineOutput.ItemScoreDetail();
                d.setGroupId(g.getId());
                d.setUnitId(SharedTicketNormalizer.SHARED_UNIT_ID);
                d.setSeq(0);
                d.setGitemId(gid);
                d.setIndkey(itemResult.indkeyByGitem().get(gid));
                BigDecimal rounded = BigDecimalMath.boundary(score);
                d.setScore(rounded);
                out.getItemScores().add(d);
                if (score != null && rounded != null && score.compareTo(rounded) != 0) {
                    CalcTrace it = tc.itemTrace(SharedTicketNormalizer.SHARED_UNIT_ID, 0, gid);
                    if (it != null) {
                        it.getSteps().add(TraceTexts.step("round",
                                "四位小数取整（四舍五入）：" + score.toPlainString()
                                        + " → " + rounded.toPlainString(), score, rounded));
                        it.setScore(rounded);
                    }
                }
            });
        }
        for (Scheme.Group g : sharedGroups) {
            Map<String, Set<String>> universe = input.getSharedUniverse() == null
                    ? null : input.getSharedUniverse().get(g.getId());
            Vote sv = sharedVotes.stream()
                    .filter(v -> g.getId().equals(v.getGroupId())).findFirst().orElse(null);
            SharedCompleteness.Result cr = SharedCompleteness.check(g, scheme, sv, universe);
            sharedCompleteness.put(g.getId(), cr);
            if (!cr.complete()) {
                //N20 显影：每组一条 warning 点名缺失槽（pendingReason 在组树统一挂 INCOMPLETE_SHARED）
                String names = cr.missing().stream()
                        .map(m -> m.indkey() + "·" + m.valueName()
                                + ("NONE".equals(m.dynId()) ? "" : "（行" + m.dynId() + "）"))
                        .collect(java.util.stream.Collectors.joining("、"));
                warn(out, "INCOMPLETE_SHARED",
                        "共评组「" + g.getName() + "」存在未填的必需值槽（" + names + "），本组待完善不出正式分");
            }
        }

        //⑥组树+⑦VETO（随⑥后序定稿：raw 见 gctx.rawByKey，scoreByKey=VETO+clamp 后定稿分）
        GroupTreeEvaluator.Ctx gctx = new GroupTreeEvaluator.Ctx();
        gctx.scheme = scheme;
        gctx.unitScoreById = unitScoreById;
        gctx.params = params;
        gctx.coef = coef;
        gctx.warnings = out.getWarnings();
        //F7-S2：VETO 在所有组节点统一吃"老票+共评合成票"合并列——规则按唯一 gitemId 匹配，
        //共评挂接的规则可作用本组/父组/根组；共享票 unitId=NONE 不在 skipped 集，正常参与触发
        List<Vote> allVotes = new ArrayList<>();
        if (input.getVotes() != null) {
            allVotes.addAll(input.getVotes());
        }
        allVotes.addAll(sharedVotes);
        gctx.votes = allVotes;
        gctx.sharedVotes = sharedVotes;
        gctx.sharedItemResults = sharedItemResults;
        gctx.sharedCompleteness = sharedCompleteness;
        gctx.unitAggregator = unitAggregator;
        gctx.tc = tc;
        VetoExecutor veto = new VetoExecutor(scheme);
        gctx.veto = veto;
        Map<String, BigDecimal> groupScore = new GroupTreeEvaluator().evaluate(gctx);
        //review 规则（只打标不执行）在组树后扫一遍进 flags；同样吃老票+共评票合并列
        veto.scanReviewRules(allVotes);
        out.setVetoFlags(veto.flags());
        //坏 VETOJSON：显影不炸算分（配置侧另有保存校验兜底）
        for (String name : veto.brokenNames()) {
            warn(out, "VETO_BAD_JSON", "指标「" + name + "」的加减分规则串损坏，本条未执行");
        }

        Map<String, EngineOutput.GroupScore> groupTotals = new LinkedHashMap<>();
        for (Scheme.Group g : scheme.getGroups()) {
            BigDecimal raw = gctx.rawByKey.get(g.getGrpkey());
            EngineOutput.GroupScore gs = new EngineOutput.GroupScore();
            gs.setRaw(raw);
            gs.setScore(groupScore.get(g.getGrpkey()));
            gs.setMaxscore(g.getMaxscore());
            gs.setInitscore(g.getInitscore());
            VetoExecutor.Outcome o = veto.outcome(g.getGrpkey());
            gs.setPlusDelta(o.plusDelta);
            gs.setMinusDelta(o.minusDelta);
            gs.setSettoMarked(o.settoMarked);
            gs.setVetoMark(o.vetoMark);
            groupTotals.put(g.getGrpkey(), gs);
        }
        out.setGroupTotals(groupTotals);

        //装配器丢弃的残票→warnings
        if (input.getDroppedTickets() != null) {
            for (EngineInput.DroppedTicket d : input.getDroppedTickets()) {
                warn(out, "DROPPED_TICKET", "单元存在填写不完整的票，已丢弃：" + d.getReason());
            }
        }

        //pending：组树/参数原因 → totalScore=null，节点树照算供查看
        String reason = gctx.pendingReason;
        if (reason == null && pr.blocked() != null) {
            reason = pr.blocked();
        }
        Scheme.Group root = rootGroup(scheme);
        BigDecimal rootScore = root == null ? null : groupScore.get(root.getGrpkey());
        //R46：回填系数自动作用痕迹（null=公式模式或 coef=1 未乘），供前端根组行显影
        out.setCoefApplied(gctx.coefApplied);
        //R47：逐节点算分留痕（关闭时为空列表，不输出字段由装配层决定）
        if (input.isTraceEnabled()) {
            out.setTraces(tc.list());
        }
        if (reason != null || rootScore == null) {
            out.setComputable(false);
            //归因（R24）：根组无分且树内无更具体 pending 时标 TOTAL_NULL（总分未出），
            //不再兜底误标 NO_VOTE"无有效样本"——样本可能全部有效（真因多为公式/结构/权重配置）
            out.setPendingReason(reason != null ? reason : "TOTAL_NULL");
            out.setTotalScore(null);
        } else {
            out.setTotalScore(BigDecimalMath.boundary(rootScore));
        }
        return out;
    }

    private void fillIndexes(Scheme s) {
        s.ensureIndexes();
    }

    private String key(Scheme.Group owner, Scheme.Unit unit) {
        return (owner == null ? "?" : owner.getGrpkey()) + "." + unit.getUnitkey();
    }

    /**评价组是否含计分指标（任一挂接存在数字/单选非佐证值；与 TicketNormalizer.scorableValueKeys 同口径）。
     *  全否=纯收集组，只留档不出分，无样本属正常而非 NO_VOTE。*/
    private boolean hasScorableItem(Scheme scheme, String groupId) {
        List<Scheme.Gitem> gis = scheme.gitemsByGroup == null ? null : scheme.gitemsByGroup.get(groupId);
        if (gis == null) {
            return false;
        }
        for (Scheme.Gitem gi : gis) {
            if (gi.getValues() == null) {
                continue;
            }
            for (Scheme.ValueDef v : gi.getValues()) {
                if (!v.isAssist() && ("3".equals(v.getValuetype()) || "11".equals(v.getValuetype()))) {
                    return true;
                }
            }
        }
        return false;
    }

    private Scheme.Group rootGroup(Scheme scheme) {
        List<Scheme.Group> roots = scheme.getGroups().stream()
                .filter(Scheme::isRootGroup).toList();
        return roots.isEmpty() ? null : roots.get(0);
    }

    private void warn(EngineOutput out, String code, String msg) {
        EngineOutput.Warning w = new EngineOutput.Warning();
        w.setCode(code);
        w.setMessage(msg);
        out.getWarnings().add(w);
    }
}
