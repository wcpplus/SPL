package org.farm2.perf.engine.score;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.engine.PerfEngines;
import org.farm2.perf.engine.PerfEnvBuilder;
import org.farm2.perf.engine.aggr.BigDecimalMath;
import org.farm2.perf.engine.expr.PerfFormulaTracer;
import org.farm2.perf.engine.model.CalcTrace;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ④票分（ITEMAGG）与⑤单元分（UNITAGGR）聚合。
 *
 * @author farm2-perf
 */
public class UnitAggregator {

    /** ④一张票在一个评价组内的票分（unit.itemagg：weighted_sum/avg/sum/formula；P4-F0 从组下沉到单元）。
     *  参与项=itemResult 中项分非 null 的 gitem（不可评/残票已在规范化期剔除）。
     *  @param warnings 非空=票内汇总公式（FORMULA_ITEM）运行错时收集 warning（M3：该票按无分剔除，
     *                  但不能静默——单元全灭上层另记 NO_VOTE，部分灭靠此 warning 显影） */
    public BigDecimal ticketScore(Scheme.Unit unit, List<Scheme.Gitem> groupGitems,
                                   ItemScoreEvaluator.Result itemResult,
                                   Map<String, BigDecimal> params, BigDecimal coef,
                                   List<EngineOutput.Warning> warnings,
                                   TraceCollector tc, int seq) {
        String itemagg = unit.getItemagg() == null || unit.getItemagg().isBlank()
                ? "weighted_sum" : unit.getItemagg();
        return aggregateItems(itemagg, unit.getFormulaItem(), unit.getId(), unit.getName(),
                groupGitems, itemResult, params, coef, warnings, tc, seq, null);
    }

    /**
     * 票内多指标项分→票分（ITEMAGG 四态），不依赖 {@link Scheme.Unit}：
     * 环评组（2）经 {@link #ticketScore} 委托（单元语义）；共评组（4，F7-S2）由组树求值器直接调用
     * （组语义：itemagg=组 childaggr、formulaItem=组 FORMULA 列、owner=组本身，每组一张合成票 seq=0）。
     *
     * @param ownerId   留痕归属 ID（2 型=单元 ID；4 型=组 ID）
     * @param ownerName 诊断文案名称
     * @param groupTrace 共评组传入的组级留痕；非空时公式/成员直接写组节点，不再注册无人查看的票级留痕
     */
    public BigDecimal aggregateItems(String itemagg, String formulaItem,
                                     String ownerId, String ownerName,
                                     List<Scheme.Gitem> groupGitems,
                                     ItemScoreEvaluator.Result itemResult,
                                     Map<String, BigDecimal> params, BigDecimal coef,
                                     List<EngineOutput.Warning> warnings,
                                     TraceCollector tc, int seq, CalcTrace groupTrace) {
        boolean tracing = tc != null && tc.enabled();
        CalcTrace trace = groupTrace != null ? groupTrace : (tracing ? baseTrace("ticket", ownerId, seq, null) : null);

        List<Scheme.Gitem> participated = new ArrayList<>();
        Map<String, BigDecimal> scoreByIndkey = new LinkedHashMap<>();
        for (Scheme.Gitem g : groupGitems) {
            BigDecimal s = itemResult.itemScore().get(g.getId());
            if (s == null) {
                continue;
            }
            participated.add(g);
            scoreByIndkey.put(g.getIndkey(), s);
            if (trace != null) {
                trace.getMembers().add(TraceTexts.member(
                        g.getIndname(), "{ind." + g.getIndkey() + "}", s,
                        g.getWeight() == null ? BigDecimal.ZERO : g.getWeight(), false));
            }
        }
        if (trace != null && groupTrace == null) {
            trace.setMechanism(itemagg);
            trace.setMechanismName(switch (itemagg) {
                case "avg" -> "票内算术平均";
                case "sum" -> "票内求和";
                case "formula" -> "票内自定义公式";
                default -> "票内按权重合计";
            });
        }
        BigDecimal result = switch (itemagg) {
            case "avg" -> BigDecimalMath.avg(scoreByIndkey.values().stream().toList());
            case "sum" -> BigDecimalMath.sum(scoreByIndkey.values().stream().toList());
            case "formula" -> {
                //R45：weight 根与 ind 同参与集（indkey→挂接权重，未配=0；百分制 /100 由公式表达）
                Map<String, BigDecimal> weightByIndkey = new LinkedHashMap<>();
                for (Scheme.Gitem g : participated) {
                    weightByIndkey.put(g.getIndkey(),
                            g.getWeight() == null ? BigDecimal.ZERO : g.getWeight());
                }
                //F7-S2：val 根=本组各挂接的塌缩原始值（indkey→valuekey→录入数/选项档分）。
                //全量挂接都给（含未出分项与佐证槽），缺值槽本就不在映射内，{val.*} 引用缺失→null 参与
                //算术抛栈→本票无分（缺数语义，N20 不拿 0 顶替）；行模板合成键 __expr_score__ 非值槽，剔除。
                Map<String, Map<String, BigDecimal>> valuesByIndkey = new LinkedHashMap<>();
                for (Scheme.Gitem g : groupGitems) {
                    Map<String, BigDecimal> folded = itemResult.foldedByGitem().get(g.getId());
                    if (folded == null || folded.isEmpty()) {
                        continue;
                    }
                    Map<String, BigDecimal> vals = new LinkedHashMap<>();
                    for (Map.Entry<String, BigDecimal> e : folded.entrySet()) {
                        if (!RowFolder.EXPR_SCORE.equals(e.getKey())) {
                            vals.put(e.getKey(), e.getValue());
                        }
                    }
                    if (!vals.isEmpty()) {
                        valuesByIndkey.put(g.getIndkey(), vals);
                    }
                }
                Map<String, Object> env = PerfEnvBuilder.itemFormula(
                        scoreByIndkey, weightByIndkey, valuesByIndkey, params, coef);
                Object r;
                try {
                    r = PerfEngines.get().evaluate(formulaItem, env);
                } catch (RuntimeException ex) {
                    //缺数语义（R28，对齐组公式口径）：指标汇总公式引用的项无分（null 参与算术）
                    //→ 本票无分 null，上层 pending/诊断承接；严禁 trycalc 因缺数 500
                    //M3：留痕，避免部分票静默消失后单元分"算成功"但样本变少
                    if (warnings != null) {
                        EngineOutput.Warning w = new EngineOutput.Warning();
                        w.setCode("FORMULA_ITEM_ERROR");
                        w.setMessage("「" + ownerName + "」的指标汇总公式执行失败（"
                                + ex.getMessage() + "），该样本未计入汇总");
                        warnings.add(w);
                    }
                    //R47：失败也产出实例化串（缺失坐标显〈未出分〉）
                    if (trace != null) {
                        trace.setFormula(formulaItem);
                        trace.setFormulaBound(PerfFormulaTracer.bind(formulaItem, env));
                        trace.setScore(null);
                        trace.getNotes().add("公式执行失败：" + ex.getMessage() + "，该样本未计入汇总");
                        if (groupTrace == null) {
                            tc.register(trace);
                        }
                    }
                    yield null;
                }
                BigDecimal bd = PerfEnvBuilder.toDecimal(r);
                if (trace != null) {
                    trace.setFormula(formulaItem);
                    trace.setFormulaBound(PerfFormulaTracer.bind(formulaItem, env));
                }
                yield bd;
            }
            default -> {
                //weighted_sum：参与项按 gitem.weight（不计分项权重 0；不可评项已剔）
                List<BigDecimalMath.Weighted> ws = new ArrayList<>();
                for (Scheme.Gitem g : participated) {
                    ws.add(new BigDecimalMath.Weighted(
                            g.getWeight() == null ? BigDecimal.ZERO : g.getWeight(),
                            scoreByIndkey.get(g.getIndkey())));
                }
                yield BigDecimalMath.weightedAverage(ws);
            }
        };
        if (trace != null) {
            if (!"formula".equals(itemagg)) {
                trace.setFormulaTemplate(switch (itemagg) {
                    case "avg" -> TraceTexts.avgTemplate(trace);
                    case "sum" -> TraceTexts.sumTemplate(trace);
                    default -> TraceTexts.weightedTemplate(trace);
                });
                trace.setExpression(switch (itemagg) {
                    case "avg" -> TraceTexts.avgExpr(trace.getMembers(), result);
                    case "sum" -> TraceTexts.sumExpr(trace.getMembers(), result);
                    default -> TraceTexts.weightedExpr(trace.getMembers(), result);
                });
            }
            trace.setScore(result);
            if (groupTrace == null) {
                trace.getSteps().add(TraceTexts.step("aggregate",
                        trace.getMechanismName() + "合成票分", null, result));
                tc.register(trace);
            }
        }
        return result;
    }

    private CalcTrace baseTrace(String stage, String unitId, Integer seq, String gitemId) {
        CalcTrace t = new CalcTrace();
        t.setStage(stage);
        t.setUnitId(unitId);
        t.setSeq(seq);
        t.setGitemId(gitemId);
        return t;
    }

    /** UNITAGGR 配置解析 */
    public record UnitAggr(String fn, Integer n, BigDecimal rate) {
        static UnitAggr parse(String raw) {
            if (raw == null || raw.isBlank() || "avg".equals(raw.trim())) {
                return new UnitAggr("avg", null, null);
            }
            String t = raw.trim();
            if (!t.startsWith("{")) {
                return new UnitAggr(t, null, null);//median 裸值
            }
            JSONObject o = JSON.parseObject(t);
            Integer n = o.getInteger("n");
            BigDecimal rate = o.getBigDecimal("rate");
            return new UnitAggr(o.getString("fn"), n, rate);
        }
    }

    /**
     * ⑤多票→单元分。
     *
     * @return null=该单元无有效票（调用方按 NO_VOTE/MINRATER 判 pending）
     */
    public EngineOutput.UnitScore aggregate(Scheme.Unit unit, Scheme.Group owner, List<BigDecimal> ticketScores,
                                            TraceCollector tc) {
        boolean tracing = tc != null && tc.enabled();
        if (ticketScores.isEmpty()) {
            return null;
        }
        CalcTrace trace = tracing ? new CalcTrace() : null;
        if (trace != null) {
            trace.setStage("unit");
            trace.setUnitId(unit.getId());
            trace.setGroupId(unit.getGroupId());
            for (int i = 0; i < ticketScores.size(); i++) {
                trace.getMembers().add(TraceTexts.member(
                        "样本 " + (i + 1), null, ticketScores.get(i), null, false));
            }
        }
        Integer min = unit.getMinrater();
        if (min != null && min > 0 && ticketScores.size() < min) {
            EngineOutput.UnitScore us = new EngineOutput.UnitScore();
            us.setVoterCount(ticketScores.size());
            us.setPendingReason("MIN_RATER");
            if (trace != null) {
                trace.setMechanism("min_rater");
                trace.setMechanismName("评价人数不足");
                trace.setScore(null);
                trace.getNotes().add("有效样本 " + ticketScores.size() + " < 最少评价人数 " + min
                        + "，单元不出分");
                tc.register(trace);
            }
            return us;
        }
        UnitAggr ua = UnitAggr.parse(unit.getUnitaggr());
        String pendingReason = null;
        boolean fallback = false;
        BigDecimal score;
        if ("count_ratio".equals(ua.fn())) {
            BigDecimal max = owner == null ? null : owner.getMaxscore();
            if (max == null || max.signum() == 0) {
                pendingReason = "COUNT_RATIO_NO_MAXSCORE";
                score = null;
                if (trace != null) {
                    trace.getNotes().add("达标率算法依赖本组满分（MAXSCORE），满分缺失无法折算");
                }
            } else {
                BigDecimal rate = ua.rate();
                long qualified = ticketScores.stream()
                        .filter(s -> rate == null
                                || s.divide(max, java.math.MathContext.DECIMAL128).compareTo(rate) >= 0)
                        .count();
                score = BigDecimalMath.countRatio((int) qualified, ticketScores.size(), max);
                if (trace != null) {
                    trace.setExpression(TraceTexts.countRatioExpr(
                            (int) qualified, ticketScores.size(), max, score));
                    if (rate != null) {
                        trace.getNotes().add("达标线：得分率 ≥ " + rate.toPlainString());
                    }
                }
            }
        } else if ("trimmean".equals(ua.fn())) {
            int n = ua.n() == null ? 1 : ua.n();
            BigDecimal v = BigDecimalMath.trimmedMean(ticketScores, n);
            if (v == null) {
                fallback = true;
                score = BigDecimalMath.avg(ticketScores);//P2-15：票数≤2n 降级 avg
                if (trace != null) {
                    trace.getNotes().add("票数 " + ticketScores.size() + " ≤ 去掉数×2（" + (2 * n)
                            + "），截尾平均降级为算术平均");
                }
            } else {
                score = v;
                if (trace != null) {
                    trace.getNotes().add("去掉最高、最低各 " + n + " 个样本后平均");
                }
            }
        } else if ("median".equals(ua.fn())) {
            score = BigDecimalMath.median(ticketScores);
        } else {
            score = BigDecimalMath.avg(ticketScores);
        }
        EngineOutput.UnitScore out = new EngineOutput.UnitScore();
        //引擎边界统一取整 4 位（SCORE decimal(18,4)；得分树单元行直接展示，防长小数）
        BigDecimal rounded = score == null ? null : BigDecimalMath.boundary(score);
        out.setScore(rounded);
        out.setVoterCount(ticketScores.size());
        out.setTrimmedFallback(fallback);
        out.setPendingReason(pendingReason);
        if (trace != null) {
            trace.setMechanism(ua.fn());
            trace.setMechanismName(switch (ua.fn()) {
                case "median" -> "中位数";
                case "trimmean" -> "截尾平均";
                case "count_ratio" -> "达标率折算";
                default -> "算术平均";
            });
            //单元层成员=运行期样本（公式文法无票变量根），原始公式给数学定义式
            trace.setFormulaTemplate(switch (ua.fn()) {
                case "median" -> "样本分排序后取中位数（偶数个取中间两个的平均）";
                case "trimmean" -> "去掉最高、最低各 n 个样本后算术平均（票数 ≤ 2n 时降级算术平均）";
                case "count_ratio" -> "达标票数 ÷ 总有效票数 × 上限分";
                default -> TraceTexts.avgTemplate(trace);
            });
            if (!"count_ratio".equals(ua.fn())) {
                trace.setExpression(TraceTexts.avgExpr(trace.getMembers(), score));
            }
            if (score != null && rounded != null && score.compareTo(rounded) != 0) {
                trace.getSteps().add(TraceTexts.step("round",
                        "四位小数取整（四舍五入）：" + score.toPlainString() + " → " + rounded.toPlainString(),
                        score, rounded));
            }
            trace.setScore(rounded);
            tc.register(trace);
        }
        return out;
    }
}
