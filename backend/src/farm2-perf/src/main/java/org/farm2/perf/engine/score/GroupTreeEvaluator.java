package org.farm2.perf.engine.score;

import org.farm2.perf.engine.PerfEngines;
import org.farm2.perf.engine.PerfEnvBuilder;
import org.farm2.perf.engine.aggr.BigDecimalMath;
import org.farm2.perf.engine.aggr.InstAggrs;
import org.farm2.perf.engine.expr.PerfFormulaTracer;
import org.farm2.perf.engine.model.CalcTrace;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.Vote;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ⑥分组树后序递归（P3 九步⑥）：评价组聚单元、聚合组聚子组、引用组聚外部行。
 * INITSCORE 仅组层加一次；⑦VETO+clamp[0,MAXSCORE] 随本步后序递归（F3 起，
 * {@link VetoExecutor#postProcess} 在每组出 raw 后定稿——子组修正自然参与父组求和）。
 *
 * <p>pending 传播（F2）：评价组任一非 skipped 单元无分（0票/MINRATER/无满分）→ 该组无分，
 * 沿父链上抛，整人 totalScore=null（节点树能算多少算多少）。引用行 block/参数 block 同理。
 *
 * @author farm2-perf
 */
public class GroupTreeEvaluator {

    /** 组求值上下文 */
    public static class Ctx {
        public Scheme scheme;
        public Map<String, EngineOutput.UnitScore> unitScoreById;
        public Map<String, BigDecimal> params;
        public BigDecimal coef;
        /** 本人的有效票集（⑦VETO 触发判定用；skipped 单元票由 VetoExecutor 自行排除） */
        public List<Vote> votes = List.of();
        /** F7-S2 共评合成票（归一后，unitId=NONE；刀4 起与 votes 合并供 VETO 触发判定） */
        public List<Vote> sharedVotes = List.of();
        /** F7-S2 共评组项分求值结果：groupId → ItemScoreEvaluator.Result（主引擎预求值） */
        public Map<String, ItemScoreEvaluator.Result> sharedItemResults = new LinkedHashMap<>();
        /** F7-S2 N20 完整性结果：groupId → SharedCompleteness.Result（主引擎预检查） */
        public Map<String, SharedCompleteness.Result> sharedCompleteness = new LinkedHashMap<>();
        /** 票内聚合器：共评组复用 aggregateItems 做组内 ITEM 聚合（主引擎注入） */
        public UnitAggregator unitAggregator;
        /** ⑦VETO 后处理器（构造于引擎，组树递归尾调用其 postProcess） */
        public VetoExecutor veto;
        /** grpkey → 组 raw 分（⑦前原值；scoreByKey 存定稿分） */
        public Map<String, BigDecimal> rawByKey = new LinkedHashMap<>();
        /** R46：根组非公式聚合自动乘系数时，记录实际生效系数（null=未自动乘：公式模式或 coef=1） */
        public BigDecimal coefApplied;
        /** R47：算分留痕收集器（traceEnabled=false 时内部全短路） */
        public TraceCollector tc;
        /** 累计 pending 原因（第一个关键缺失） */
        public String pendingReason;
        public List<EngineOutput.Warning> warnings = new ArrayList<>();

        void pending(String reason) {
            if (this.pendingReason == null) {
                this.pendingReason = reason;
            }
        }
    }

    /** grpkey → 组定稿分（⑦VETO+钳制后，无分 null）；raw 见 Ctx.rawByKey */
    public Map<String, BigDecimal> evaluate(Ctx ctx) {
        Map<String, BigDecimal> scoreByKey = new LinkedHashMap<>();
        List<Scheme.Group> roots = ctx.scheme.getGroups().stream()
                .filter(Scheme::isRootGroup).toList();
        for (Scheme.Group root : roots) {
            evalNode(root, scoreByKey, ctx);
        }
        return scoreByKey;
    }

    /** 组求值中间产物：raw=⑦前原值（含 R46 系数），trace=本组留痕（pending 无迹时为 null） */
    private record NodeEval(BigDecimal raw, CalcTrace trace) {
    }

    private BigDecimal evalNode(Scheme.Group g, Map<String, BigDecimal> scoreByKey, Ctx ctx) {
        NodeEval ne = switch (g.getGrouptype()) {
            case "3" -> evalRefGroup(g, ctx);
            case "2" -> evalEvalGroup(g, scoreByKey, ctx);
            case "4" -> evalSharedGroup(g, ctx);
            default -> evalAggregateGroup(g, scoreByKey, ctx);
        };
        BigDecimal raw = ne.raw();
        CalcTrace trace = ne.trace();
        //R46：系数自动参与总分——根组且非公式聚合时，VETO/clamp 之前乘一次（只作用总分层，
        //子组/单元/指标分不乘）；公式模式不自动乘（{sheet.coef} 显式引用才生效）；coef=1 跳过保存量黄金值
        if (raw != null && Scheme.isRootGroup(g)
                && !"formula".equals(g.getChildaggr() == null || g.getChildaggr().isBlank()
                        ? "weighted_sum" : g.getChildaggr())
                && ctx.coef != null && ctx.coef.compareTo(BigDecimal.ONE) != 0) {
            if (trace != null) {
                trace.getSteps().add(TraceTexts.step("coef",
                        "根组自动乘系数 ×" + ctx.coef.toPlainString() + "（仅作用总分一次）",
                        raw, raw.multiply(ctx.coef)));
            }
            raw = raw.multiply(ctx.coef);
            ctx.coefApplied = ctx.coef;
        }
        ctx.rawByKey.put(g.getGrpkey(), raw);
        //⑦定稿：VETO 应用+clamp[0,MAXSCORE]（MAXSCORE 非空时；零规则组同钳）；父组聚合用定稿分
        BigDecimal score = ctx.veto.postProcess(g, raw, ctx.votes, ctx.tc, trace);
        //引擎边界统一取整 4 位 HALF_UP（SCORE_SCALE）：组分（groupTotals）与 totalScore 同口径，
        //否则根组 weighted_avg 嵌套会带出长小数（真机 71.27111111111111）
        if (score != null) {
            BigDecimal rounded = BigDecimalMath.boundary(score);
            if (trace != null && score.compareTo(rounded) != 0) {
                trace.getSteps().add(TraceTexts.step("round",
                        "四位小数取整（四舍五入）：" + score.toPlainString() + " → " + rounded.toPlainString(),
                        score, rounded));
            }
            score = rounded;
        }
        if (trace != null) {
            trace.setScore(score);
            ctx.tc.register(trace);
        }
        scoreByKey.put(g.getGrpkey(), score);
        return score;
    }

    private boolean tracing(Ctx ctx) {
        return ctx.tc != null && ctx.tc.enabled();
    }

    private CalcTrace baseGroupTrace(Scheme.Group g) {
        CalcTrace t = new CalcTrace();
        t.setStage("group");
        t.setGroupId(g.getId());
        return t;
    }

    /** 初始分步骤（INITSCORE 非空才追加） */
    private BigDecimal withInitStep(Scheme.Group g, BigDecimal base, CalcTrace trace) {
        if (g.getInitscore() == null) {
            return base;
        }
        BigDecimal after = base.add(g.getInitscore());
        if (trace != null) {
            trace.getSteps().add(TraceTexts.step("init",
                    "加初始分 " + g.getInitscore().toPlainString(), base, after));
        }
        return after;
    }

    /** 非公式聚合的原始公式（变量坐标形式）与代入值后的引擎生成算式 */
    private void fillAggregateExpression(CalcTrace trace, String childaggr, BigDecimal result) {
        if (trace == null || "formula".equals(childaggr)) {
            return;
        }
        trace.setFormulaTemplate(switch (childaggr) {
            case "avg" -> TraceTexts.avgTemplate(trace);
            case "sum" -> TraceTexts.sumTemplate(trace);
            default -> TraceTexts.weightedTemplate(trace);
        });
        trace.setExpression(switch (childaggr) {
            case "avg" -> TraceTexts.avgExpr(trace.getMembers(), result);
            case "sum" -> TraceTexts.sumExpr(trace.getMembers(), result);
            default -> TraceTexts.weightedExpr(trace.getMembers(), result);
        });
    }

    /** 评价组：聚单元（CHILDAGGR）+INITSCORE */
    private NodeEval evalEvalGroup(Scheme.Group g, Map<String, BigDecimal> scoreByKey, Ctx ctx) {
        boolean tracing = tracing(ctx);
        CalcTrace trace = tracing ? baseGroupTrace(g) : null;
        //纯收集组（全部挂接无计分值）：本就不出分，静默 null（不冒泡 pending——
        //单元行的 NO_SCORABLE 标记仍在 UnitScore 上供明细展示；父组按有权重孩子正常算分）
        if (!hasScorableItem(g.getId(), ctx)) {
            return new NodeEval(null, null);
        }
        List<Scheme.Unit> units = ctx.scheme.unitsByGroup.getOrDefault(g.getId(), List.of());
        List<BigDecimalMath.Weighted> weighted = new ArrayList<>();
        List<BigDecimal> plain = new ArrayList<>();
        Map<String, BigDecimal> unitTotalById = new LinkedHashMap<>();
        for (Scheme.Unit u : units) {
            if (u.isSkipped()) {
                continue;//FAILSAFE 废弃：预设缺失，剩余重归一化
            }
            EngineOutput.UnitScore us = ctx.unitScoreById.get(u.getId());
            if (us == null) {
                ctx.pending("NO_VOTE");
                return new NodeEval(null, null);
            }
            if (us.getPendingReason() != null) {
                if ("NO_SCORABLE".equals(us.getPendingReason())) {
                    continue;//纯收集单元：跳过不冒泡，其余兄弟单元照常聚分
                }
                ctx.pending(us.getPendingReason());
                return new NodeEval(null, null);
            }
            if (us.getScore() == null) {
                ctx.pending("NO_VOTE");
                return new NodeEval(null, null);
            }
            unitTotalById.put(u.getId(), us.getScore());
            weighted.add(new BigDecimalMath.Weighted(
                    u.getWeight() == null ? BigDecimal.ZERO : u.getWeight(), us.getScore()));
            plain.add(us.getScore());
            if (trace != null) {
                trace.getMembers().add(TraceTexts.member(u.getName(),
                        "{grp." + u.getUnitkey() + ".total}", us.getScore(),
                        u.getWeight() == null ? BigDecimal.ZERO : u.getWeight(), false));
            }
        }
        if (weighted.isEmpty()) {
            ctx.pending("NO_VOTE");
            return new NodeEval(null, null);
        }
        String childaggr = g.getChildaggr() == null || g.getChildaggr().isBlank()
                ? "weighted_sum" : g.getChildaggr();
        if (trace != null) {
            trace.setMechanism(childaggr);
            trace.setMechanismName(switch (childaggr) {
                case "avg" -> "单元算术平均";
                case "sum" -> "单元求和";
                case "formula" -> "单元自定义公式";
                default -> "单元按权重合计";
            });
        }
        BigDecimal base;
        if ("formula".equals(childaggr)) {
            Map<String, Scheme.Unit> byKey = new LinkedHashMap<>();
            units.stream().filter(u -> !u.isSkipped()).forEach(u -> byKey.put(u.getUnitkey(), u));
            Map<String, Object> env = PerfEnvBuilder.childEvalGroup(byKey, unitTotalById, ctx.params, ctx.coef);
            Object r;
            try {
                r = PerfEngines.get().evaluate(g.getFormula(), env);
            } catch (RuntimeException ex) {
                //兜底：公式引用了 env 缺失坐标等运行时算术错，按缺数置 null 不抛栈（trycalc 不应 500）
                //M3 诚实归因：除零/坏坐标等非"子组缺分"运行错必须留痕，不能静默少算一个单元
                ctx.pending("FORMULA_RUNTIME_ERROR");
                if (trace != null) {
                    trace.setFormula(g.getFormula());
                    trace.setFormulaBound(PerfFormulaTracer.bind(g.getFormula(), env));
                    trace.setScore(null);
                    trace.getNotes().add("公式执行失败：" + ex.getMessage());
                }
                return new NodeEval(null, trace);
            }
            base = PerfEnvBuilder.toDecimal(r);
            if (trace != null) {
                trace.setFormula(g.getFormula());
                trace.setFormulaBound(PerfFormulaTracer.bind(g.getFormula(), env));
            }
        } else {
            base = switch (childaggr) {
                case "avg" -> BigDecimalMath.avg(plain);
                case "sum" -> BigDecimalMath.sum(plain);
                default -> BigDecimalMath.weightedAverage(weighted);
            };
            fillAggregateExpression(trace, childaggr, base);
        }
        if (base == null) {
            return new NodeEval(null, trace);
        }
        if (trace != null) {
            trace.getSteps().add(TraceTexts.step("aggregate", trace.getMechanismName(), null, base));
        }
        return new NodeEval(withInitStep(g, base, trace), trace);
    }

    /**
     * 共评组（4，F7-S2）：无单元/票分层级——全组一张共填合成票，主引擎已预求项分（sharedItemResults）
     * 与 N20 完整性（sharedCompleteness）。本方法：N20 闸 → 组内 ITEM 聚合（childaggr 四态，
     * 复用 {@link UnitAggregator#aggregateItems}）→ INITSCORE；VETO/clamp/coef 仍走 evalNode 统一尾段。
     */
    private NodeEval evalSharedGroup(Scheme.Group g, Ctx ctx) {
        boolean tracing = tracing(ctx);
        CalcTrace trace = tracing ? baseGroupTrace(g) : null;
        //纯收集组（挂接均无计分值）：与环评组同口径静默 null
        if (!hasScorableItem(g.getId(), ctx)) {
            return new NodeEval(null, null);
        }
        SharedCompleteness.Result comp = ctx.sharedCompleteness.get(g.getId());
        if (comp == null || !comp.complete()) {
            //N20：必需槽未填齐，整组 pending 且不重新归一伪装正常分
            ctx.pending("INCOMPLETE_SHARED");
            if (trace != null) {
                trace.setMechanism("shared_incomplete");
                trace.setMechanismName("共填完整性闸（N20）");
                List<String> names = comp == null ? List.of()
                        : comp.missing().stream()
                            .map(m -> m.indkey() + "·" + m.valueName()
                                    + ("NONE".equals(m.dynId()) ? "" : "（行" + m.dynId() + "）"))
                            .toList();
                trace.getNotes().add("必需值槽未填齐，不出正式分："
                        + (names.isEmpty() ? "共填票缺失" : String.join("、", names)));
                trace.setScore(null);
            }
            return new NodeEval(null, trace);
        }
        ItemScoreEvaluator.Result itemResult = ctx.sharedItemResults.get(g.getId());
        if (itemResult == null) {
            ctx.pending("INCOMPLETE_SHARED");
            return new NodeEval(null, trace);
        }
        List<Scheme.Gitem> gitems = ctx.scheme.gitemsByGroup == null
                ? List.of() : ctx.scheme.gitemsByGroup.getOrDefault(g.getId(), List.of());
        String itemagg = g.getChildaggr() == null || g.getChildaggr().isBlank()
                ? "weighted_sum" : g.getChildaggr();
        if (trace != null) {
            trace.setMechanism(itemagg);
            trace.setMechanismName(switch (itemagg) {
                case "avg" -> "共评组算术平均";
                case "sum" -> "共评组求和";
                case "formula" -> "共评组自定义公式";
                default -> "共评组按权重合计";
            });
        }
        BigDecimal base = ctx.unitAggregator.aggregateItems(itemagg, g.getFormula(),
                g.getId(), g.getName(), gitems, itemResult, ctx.params, ctx.coef,
                ctx.warnings, ctx.tc, 0, trace);
        if (base == null) {
            return new NodeEval(null, trace);
        }
        if (trace != null) {
            trace.getSteps().add(TraceTexts.step("aggregate", "共评组合成票分", null, base));
        }
        return new NodeEval(withInitStep(g, base, trace), trace);
    }

    /** 聚合组/根：聚子组 +INITSCORE */
    private NodeEval evalAggregateGroup(Scheme.Group g, Map<String, BigDecimal> scoreByKey, Ctx ctx) {
        boolean tracing = tracing(ctx);
        CalcTrace trace = tracing ? baseGroupTrace(g) : null;
        List<Scheme.Group> children = ctx.scheme.getGroups().stream()
                .filter(x -> g.getId().equals(x.getParentId())).toList();
        List<BigDecimalMath.Weighted> weighted = new ArrayList<>();
        List<BigDecimal> plain = new ArrayList<>();
        Map<String, BigDecimal> childKeyToScore = new LinkedHashMap<>();
        Map<String, Scheme.Group> keyToGroup = new LinkedHashMap<>();
        for (Scheme.Group c : children) {
            BigDecimal cs = evalNode(c, scoreByKey, ctx);
            if (cs == null) {
                continue;//子组无分：结构固定，不重归一（父组按有权重的孩子算会分母失真——
                //       但聚合组结构在配置时固定，子组无分通常源于 pending，已记原因；此处继续供查看）
            }
            childKeyToScore.put(c.getGrpkey(), cs);
            keyToGroup.put(c.getGrpkey(), c);
            weighted.add(new BigDecimalMath.Weighted(
                    c.getWeight() == null ? BigDecimal.ZERO : c.getWeight(), cs));
            plain.add(cs);
            if (trace != null) {
                trace.getMembers().add(TraceTexts.member(c.getName(),
                        "{grp." + c.getGrpkey() + ".total}", cs,
                        c.getWeight() == null ? BigDecimal.ZERO : c.getWeight(), false));
            }
        }
        String childaggr = g.getChildaggr() == null || g.getChildaggr().isBlank()
                ? "weighted_sum" : g.getChildaggr();
        if (trace != null) {
            trace.setMechanism(childaggr);
            trace.setMechanismName(switch (childaggr) {
                case "avg" -> "子组算术平均";
                case "sum" -> "子组求和";
                case "formula" -> "子组自定义公式";
                default -> "子组按权重合计";
            });
        }
        BigDecimal base;
        if ("formula".equals(childaggr)) {
            //缺数语义（§9）：公式引用的任一子组无分（缺数据/缺票/引用缺失），整式无意义→本组无分 null，
            //由上层 pending/预检/强制运算承接；严禁让 null 进 Aviator 算术抛栈（trycalc 不应 500）。
            //归因（R24）：此处显式记 FORMULA_CHILD_MISSING——上层兜底不再误标"无有效样本"（样本可能全有效）
            List<Scheme.Group> missingReferenced = children.stream()
                    .filter(c -> c.getGrpkey() != null
                            && !childKeyToScore.containsKey(c.getGrpkey())
                            && formulaReferencesChild(g.getFormula(), c.getGrpkey()))
                    .toList();
            if (!missingReferenced.isEmpty()) {
                //结构归因（2026-11-05 真机拍板方案一）：子树含评价组却无任何计分挂接=纯收集，
                //永不出分且配置期本应硬拦；与"该出分但缺数据"区分，warning 点名具体子组
                List<Scheme.Group> structural = missingReferenced.stream()
                        .filter(c -> subtreeContainsEvalGroup(c, ctx) && !subtreeHasScorable(c, ctx))
                        .toList();
                if (!structural.isEmpty()) {
                    ctx.pending("FORMULA_CHILD_NON_SCORABLE");
                    String names = structural.stream()
                            .map(c -> c.getName() + "（" + c.getGrpkey() + "）")
                            .collect(java.util.stream.Collectors.joining("、"));
                    EngineOutput.Warning w = new EngineOutput.Warning();
                    w.setCode("FORMULA_CHILD_NON_SCORABLE");
                    w.setMessage("公式引用的子组「" + names
                            + "」为纯收集组（无计分指标，永不出分），请移除该公式变量");
                    ctx.warnings.add(w);
                } else {
                    ctx.pending("FORMULA_CHILD_MISSING");
                }
                if (trace != null) {
                    //R47：用在圈子组的部分环境实例化，缺失坐标自然显〈未出分〉；成员表单列缺失子组
                    Map<String, Object> partial = PerfEnvBuilder.childAggregateGroup(
                            childKeyToScore, keyToGroup, ctx.params, ctx.coef);
                    trace.setFormula(g.getFormula());
                    trace.setFormulaBound(PerfFormulaTracer.bind(g.getFormula(), partial));
                    for (Scheme.Group c : missingReferenced) {
                        trace.getMembers().add(TraceTexts.member(c.getName(),
                                "{grp." + c.getGrpkey() + ".total}", null,
                                c.getWeight() == null ? BigDecimal.ZERO : c.getWeight(), true));
                    }
                    trace.setScore(null);
                }
                return new NodeEval(null, trace);
            }
            Map<String, Object> env = PerfEnvBuilder.childAggregateGroup(
                    childKeyToScore, keyToGroup, ctx.params, ctx.coef);
            Object r;
            try {
                r = PerfEngines.get().evaluate(g.getFormula(), env);
            } catch (RuntimeException ex) {
                //兜底：公式引用了 env 缺失值等运行时算术错（如 nil×数值、除零、坏坐标），按缺数置 null，不抛栈
                //M3 诚实归因：FORMULA_CHILD_MISSING 只覆盖"引用真实子组无分"，其余运行错在此留痕，
                //避免父组加权静默剔除本组、总分"算成功"却少算一组
                ctx.pending("FORMULA_RUNTIME_ERROR");
                if (trace != null) {
                    trace.setFormula(g.getFormula());
                    trace.setFormulaBound(PerfFormulaTracer.bind(g.getFormula(), env));
                    trace.setScore(null);
                    trace.getNotes().add("公式执行失败：" + ex.getMessage());
                }
                return new NodeEval(null, trace);
            }
            base = PerfEnvBuilder.toDecimal(r);
            if (trace != null) {
                trace.setFormula(g.getFormula());
                trace.setFormulaBound(PerfFormulaTracer.bind(g.getFormula(), env));
            }
        } else {
            base = switch (childaggr) {
                case "avg" -> BigDecimalMath.avg(plain);
                case "sum" -> BigDecimalMath.sum(plain);
                default -> BigDecimalMath.weightedAverage(weighted);
            };
            fillAggregateExpression(trace, childaggr, base);
        }
        if (base == null) {
            return new NodeEval(null, trace);
        }
        if (trace != null) {
            trace.getSteps().add(TraceTexts.step("aggregate", trace.getMechanismName(), null, base));
        }
        return new NodeEval(withInitStep(g, base, trace), trace);
    }

    /**
     * 公式是否引用了某子组坐标（grp.&lt;grpkey&gt;），大小写敏感（R27 蛇形小写口径）。
     * L1 善后：必须带词边界——裸 contains 会让 grpkey g1 误命中 grp.g10（键互为前缀），
     * 导致子组缺分时 FORMULA_CHILD_MISSING 误报。键后允许 '.'/'}'/空白/运算符，不允许标识符续字符。
     */
    private boolean formulaReferencesChild(String formula, String childGrpkey) {
        if (formula == null || childGrpkey == null) {
            return false;
        }
        String needle = "grp." + childGrpkey;
        int idx = formula.indexOf(needle);
        while (idx >= 0) {
            int after = idx + needle.length();
            if (after >= formula.length()
                    || !isIdentifierPart(formula.charAt(after))) {
                return true;
            }
            idx = formula.indexOf(needle, after);
        }
        return false;
    }

    /** R27 标识符续字符：小写字母/数字/下划线 */
    private boolean isIdentifierPart(char c) {
        return c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_';
    }

    /** 引用组：refs 行（skip/zero/block 缺失策略）+CHILDAGGR/formula +INITSCORE */
    private NodeEval evalRefGroup(Scheme.Group g, Ctx ctx) {
        boolean tracing = tracing(ctx);
        CalcTrace trace = tracing ? baseGroupTrace(g) : null;
        List<Scheme.RefLine> lines = ctx.scheme.getRefs() == null ? List.of()
                : ctx.scheme.getRefs().stream().filter(r -> g.getId().equals(r.getGroupId())).toList();
        List<BigDecimalMath.Weighted> weighted = new ArrayList<>();
        List<BigDecimal> plain = new ArrayList<>();
        Map<String, BigDecimal> prokeyScore = new LinkedHashMap<>();
        Map<String, Scheme.Group> keyToGroup = new LinkedHashMap<>();
        for (Scheme.RefLine line : lines) {
            BigDecimal v = InstAggrs.apply(line.getInstaggr(), line.getResolvedScores());
            if (v == null) {
                String policy = line.getMissingpolicy() == null ? "skip" : line.getMissingpolicy();
                switch (policy) {
                    case "block" -> {
                        ctx.pending("BLOCKED_REF");
                        if (trace != null) {
                            trace.getNotes().add("引用项目「" + line.getProkey()
                                    + "」无实例分且缺失策略=block，整组不出分");
                        }
                        return new NodeEval(null, trace);
                    }
                    case "zero" -> {
                        v = BigDecimal.ZERO;
                        if (trace != null) {
                            trace.getNotes().add("引用项目「" + line.getProkey()
                                    + "」无实例分，按 zero 策略补 0");
                        }
                    }
                    default -> {
                        if (trace != null) {
                            trace.getNotes().add("引用项目「" + line.getProkey()
                                    + "」无实例分，按 skip 策略跳过，剩余行重归一化");
                        }
                        continue;//skip：行不参与，剩余重归一化
                    }
                }
            }
            weighted.add(new BigDecimalMath.Weighted(
                    line.getWeight() == null ? BigDecimal.ZERO : line.getWeight(), v));
            plain.add(v);
            prokeyScore.put(line.getProkey(), v);
            Scheme.Group fake = new Scheme.Group();
            fake.setGrpkey(line.getProkey());
            //R45：伪节点带引用行权重，供 {grp.prokey.weight} 取值（未配=0，与加权聚合同口径）
            fake.setWeight(line.getWeight());
            keyToGroup.put(line.getProkey(), fake);
            if (trace != null) {
                trace.getMembers().add(TraceTexts.member(line.getProkey(),
                        "{grp." + line.getProkey() + ".total}", v,
                        line.getWeight() == null ? BigDecimal.ZERO : line.getWeight(), false));
            }
        }
        if (weighted.isEmpty()) {
            //全部 skip：无任何参与行（block 已单独返回）；按无分处理
            ctx.pending("BLOCKED_REF");
            return new NodeEval(null, trace);
        }
        String childaggr = g.getChildaggr() == null || g.getChildaggr().isBlank()
                ? "weighted_sum" : g.getChildaggr();
        if (trace != null) {
            trace.setMechanism(childaggr);
            trace.setMechanismName(switch (childaggr) {
                case "avg" -> "引用行算术平均";
                case "sum" -> "引用行求和";
                case "formula" -> "引用行自定义公式";
                default -> "引用行按权重合计";
            });
        }
        BigDecimal base;
        if ("formula".equals(childaggr)) {
            Map<String, Object> env = PerfEnvBuilder.childAggregateGroup(
                    prokeyScore, keyToGroup, ctx.params, ctx.coef);
            Object r;
            try {
                r = PerfEngines.get().evaluate(g.getFormula(), env);
            } catch (RuntimeException ex) {
                //公式引用了缺失行（nil×数值等运行时算术错）：按缺数置 null，不抛栈
                //M3 诚实归因：block 策略已记 BLOCKED_REF（first-wins 不覆盖），其余运行错在此留痕
                ctx.pending("FORMULA_RUNTIME_ERROR");
                if (trace != null) {
                    trace.setFormula(g.getFormula());
                    trace.setFormulaBound(PerfFormulaTracer.bind(g.getFormula(), env));
                    trace.setScore(null);
                    trace.getNotes().add("公式执行失败：" + ex.getMessage());
                }
                return new NodeEval(null, trace);
            }
            base = PerfEnvBuilder.toDecimal(r);
            if (trace != null) {
                trace.setFormula(g.getFormula());
                trace.setFormulaBound(PerfFormulaTracer.bind(g.getFormula(), env));
            }
        } else {
            base = switch (childaggr) {
                case "avg" -> BigDecimalMath.avg(plain);
                case "sum" -> BigDecimalMath.sum(plain);
                default -> BigDecimalMath.weightedAverage(weighted);
            };
            fillAggregateExpression(trace, childaggr, base);
        }
        if (base == null) {
            return new NodeEval(null, trace);
        }
        if (trace != null) {
            trace.getSteps().add(TraceTexts.step("aggregate", trace.getMechanismName(), null, base));
        }
        return new NodeEval(withInitStep(g, base, trace), trace);
    }

    /**子树是否含评价组（grouptype=2；引用组分支跳过——被引项目数据运行期才知，不做纯收集结构判定）*/
    private boolean subtreeContainsEvalGroup(Scheme.Group node, Ctx ctx) {
        if ("2".equals(node.getGrouptype())) {
            return true;
        }
        for (Scheme.Group c : childrenOf(node, ctx)) {
            if ("3".equals(c.getGrouptype())) {
                continue;
            }
            if (subtreeContainsEvalGroup(c, ctx)) {
                return true;
            }
        }
        return false;
    }

    /**子树内是否存在可出分评价组（任一评价组含计分挂接；与配置期 PerfFormulaUtils 同口径）*/
    private boolean subtreeHasScorable(Scheme.Group node, Ctx ctx) {
        if (hasScorableItem(node.getId(), ctx)) {
            return true;
        }
        for (Scheme.Group c : childrenOf(node, ctx)) {
            if ("3".equals(c.getGrouptype())) {
                continue;
            }
            if (subtreeHasScorable(c, ctx)) {
                return true;
            }
        }
        return false;
    }

    private List<Scheme.Group> childrenOf(Scheme.Group node, Ctx ctx) {
        return ctx.scheme.getGroups().stream()
                .filter(x -> node.getId().equals(x.getParentId())).toList();
    }

    /**评价组是否含计分指标（与 TicketNormalizer.scorableValueKeys 同口径：数字/单选且非佐证）*/
    private boolean hasScorableItem(String groupId, Ctx ctx) {
        List<Scheme.Gitem> gis = ctx.scheme.gitemsByGroup == null
                ? List.of() : ctx.scheme.gitemsByGroup.getOrDefault(groupId, List.of());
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
}
