package org.farm2.perf.engine.score;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.engine.model.CalcTrace;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.Vote;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ⑦VETOJSON 后处理（P3 §十，F3）：随⑥后序递归，被作用组"下级聚合完成、INITSCORE 加完"后应用——
 * 子组修正自然参与父组求和，根组规则最后作用。
 *
 * <p>执行语义（R5/§8.1）：
 * <ul>
 * <li>触发=option 任一票选中该档 / number 任一票（含任一动态行）值入 [min,max] 闭区间（空端不限）；
 *     同一规则对同一人只作用一次，不按票数叠加；FAILSAFE skipped 单元的票不参与触发；</li>
 * <li>add 正/负双线独立累计封顶：plusDelta/minusDelta（负向按绝对值）分别钳于 CAPPLUS/CAPMINUS（NULL 不限），
 *     +10/−3、cap±5→+5−3=净+2；setto 置分不进累加器；</li>
 * <li>同组多规则全序=规则所属组 treecode+gitem sortcode；review=true 只产 vetoFlags 不执行（无作用域）；</li>
 * <li>组分定稿 clamp[0,MAXSCORE]（MAXSCORE 非空时；空=不钳，03"保留 105"案）——VETO 规则为零的组同钳；</li>
 * <li>vetoMark=命中任意 setto(0)（如 04 师德否决），进 flags 供测试卡显影与 P5 公示/校准。</li>
 * </ul>
 *
 * <p>纯函数（零 DAO/零 Spring）；坏 VETOJSON 出 warning 不炸算分。"/次"乘子不支持（§1.2）。
 *
 * @author farm2-perf
 */
public class VetoExecutor {

    /** 解析后的一条加减分规则（一个挂接指标的 VETOJSON；执行规则 scope=祖先链组 ID） */
    static class Rule {
        Scheme.Gitem gitem;
        /** 规则所属组（挂接所在组；排序键 treecode 用） */
        Scheme.Group ownerGroup;
        /** 作用域组 ID（祖先链上任意组，根组=总分）；review 规则恒空 */
        String scopeGroupId;
        /** option / number */
        String triggerType;
        String valueKey;
        String optValue;
        BigDecimal min;
        BigDecimal max;
        /** add / setto；review=true 时无 */
        String op;
        BigDecimal value;
        boolean review;
    }

    /** 组级执行结果（plusDelta/minusDelta=双线累加器终值；settoMarked/vetoMark 显影用） */
    public static class Outcome {
        public final BigDecimal plusDelta;
        public final BigDecimal minusDelta;
        public final boolean settoMarked;
        public final boolean vetoMark;

        Outcome(BigDecimal plusDelta, BigDecimal minusDelta, boolean settoMarked, boolean vetoMark) {
            this.plusDelta = plusDelta;
            this.minusDelta = minusDelta;
            this.settoMarked = settoMarked;
            this.vetoMark = vetoMark;
        }
    }

    private static final Outcome ZERO = new Outcome(BigDecimal.ZERO, BigDecimal.ZERO, false, false);

    /** 目标组 ID → 有序执行规则（全序=所属组 treecode+gitem sortcode+gitemId 稳定尾键） */
    private final Map<String, List<Rule>> rulesByScope = new LinkedHashMap<>();
    /** review 规则（只打标不执行；无作用域，命中 flag 的 scopeGrpkey=null） */
    private final List<Rule> reviewRules = new ArrayList<>();
    /** FAILSAFE skipped 单元（其票不参与触发；物化自 Scheme.Unit.skipped） */
    private final Set<String> skippedUnitIds = new LinkedHashSet<>();
    /** 命中即记（顺序=执行序）；引擎随输出带出 */
    private final List<EngineOutput.VetoFlag> flags = new ArrayList<>();
    /** grpkey → 执行结果（含零规则组：Outcome 全零，供 GroupScore 填充） */
    private final Map<String, Outcome> outcomes = new LinkedHashMap<>();
    /** 坏 VETOJSON 的指标名（构造期收集；引擎转 warnings 显影不炸算分） */
    private final List<String> brokenNames = new ArrayList<>();

    public VetoExecutor(Scheme scheme) {
        for (Scheme.Unit u : scheme.getUnits() == null ? List.<Scheme.Unit>of() : scheme.getUnits()) {
            if (u.isSkipped()) {
                skippedUnitIds.add(u.getId());
            }
        }
        for (Scheme.Gitem gi : scheme.getGitems() == null ? List.<Scheme.Gitem>of() : scheme.getGitems()) {
            //VETO=0 显式关（前端保存关开关即清 vetojson，双保险）；vetojson 空白=无规则
            if (StringUtils.isBlank(gi.getVetojson()) || "0".equals(gi.getVeto())) {
                continue;
            }
            Rule r = parse(gi, scheme);
            if (r == null) {
                brokenNames.add(indName(gi));
            } else if (r.review) {
                reviewRules.add(r);
            } else {
                rulesByScope.computeIfAbsent(r.scopeGroupId, k -> new ArrayList<>()).add(r);
            }
        }
        for (List<Rule> list : rulesByScope.values()) {
            list.sort(Comparator
                    .comparing((Rule r) -> r.ownerGroup == null || r.ownerGroup.getTreecode() == null
                            ? "" : r.ownerGroup.getTreecode())
                    .thenComparing(r -> r.gitem.getSortcode() == null ? Integer.MAX_VALUE : r.gitem.getSortcode())
                    .thenComparing(r -> r.gitem.getId() == null ? "" : r.gitem.getId()));
        }
    }

    /** VETOJSON 解析（{trigger,action,review}；action 在 review=true 时缺位）；null=坏配置跳过 */
    private Rule parse(Scheme.Gitem gi, Scheme s) {
        JSONObject obj;
        JSONObject trig;
        try {
            obj = JSON.parseObject(gi.getVetojson());
            trig = obj == null ? null : obj.getJSONObject("trigger");
        } catch (Exception e) {
            return null;
        }
        if (trig == null || StringUtils.isBlank(trig.getString("valueKey"))) {
            return null;
        }
        Rule r = new Rule();
        r.gitem = gi;
        r.ownerGroup = s.groupById.get(gi.getGroupId());
        r.triggerType = "number".equals(trig.getString("type")) ? "number" : "option";
        r.valueKey = trig.getString("valueKey");
        r.optValue = trig.getString("optValue");
        r.min = trig.getBigDecimal("min");
        r.max = trig.getBigDecimal("max");
        r.review = Boolean.TRUE.equals(obj.getBoolean("review"));
        if (r.review) {
            return r;//纯打标：无 action/作用域
        }
        JSONObject action = obj.getJSONObject("action");
        if (action == null) {
            return null;
        }
        r.scopeGroupId = action.getString("scope");
        r.op = "setto".equals(action.getString("op")) ? "setto" : "add";
        r.value = action.getBigDecimal("value");
        if (StringUtils.isBlank(r.scopeGroupId) || r.value == null
                || ("add".equals(r.op) && r.value.signum() == 0)) {
            return null;//缺作用域/缺值/add=0（编辑器口径）=坏配置
        }
        return r;
    }

    /** 触发命中：任一有效票（skipped 单元除外；含任一动态行）满足触发条件即 true */
    private boolean hit(Rule r, List<Vote> votes) {
        for (Vote vote : votes == null ? List.<Vote>of() : votes) {
            if (vote.getUnitId() == null || skippedUnitIds.contains(vote.getUnitId())) {
                continue;
            }
            for (Vote.ItemVote item : vote.getItems() == null ? List.<Vote.ItemVote>of() : vote.getItems()) {
                if (!r.gitem.getId().equals(item.getGitemId())) {
                    continue;
                }
                for (Vote.RowValue row : item.getRows() == null ? List.<Vote.RowValue>of() : item.getRows()) {
                    if (matches(r, row)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean matches(Rule r, Vote.RowValue row) {
        if ("number".equals(r.triggerType)) {
            BigDecimal v = row.num(r.valueKey);
            if (v == null) {
                return false;
            }
            if (r.min != null && v.compareTo(r.min) < 0) {
                return false;
            }
            return r.max == null || v.compareTo(r.max) <= 0;
        }
        String v = row.opt(r.valueKey);
        return v != null && v.equals(r.optValue);
    }

    /**
     * 组分定稿（⑥后序递归尾调用）：VETO 应用 + clamp[0,MAXSCORE]（非空时）。
     * raw=null（无分/pending）→ 规则不执行（分保持 null），命中仍进 flags 供诊断。
     * R47：tc/trace 非空时同步追加规则步骤与钳制步骤到算分留痕。
     */
    public BigDecimal postProcess(Scheme.Group g, BigDecimal raw, List<Vote> votes,
                                  TraceCollector tc, CalcTrace trace) {
        List<Rule> rules = rulesByScope.getOrDefault(g.getId(), List.of());
        if (raw == null) {
            for (Rule r : rules) {
                if (hit(r, votes)) {
                    //组未出分=规则未实际执行：只显影触发，不带动作值
                    flags.add(flag(r, g, null, null, null));
                    if (trace != null) {
                        trace.getNotes().add("规则命中但本组未出分，未执行：" + triggerDesc(r));
                    }
                }
            }
            outcomes.put(g.getGrpkey(), ZERO);
            return null;
        }
        BigDecimal score = raw;
        BigDecimal plus = BigDecimal.ZERO;
        BigDecimal minus = BigDecimal.ZERO;
        boolean settoMarked = false;
        boolean vetoMark = false;
        for (Rule r : rules) {
            if (!hit(r, votes)) {
                continue;
            }
            if ("setto".equals(r.op)) {
                flags.add(flag(r, g, r.op, r.value, r.value));
                if (trace != null) {
                    trace.getSteps().add(TraceTexts.step("rule_setto",
                            triggerDesc(r) + " → 置为 " + r.value.toPlainString(), score, r.value));
                }
                score = r.value;
                settoMarked = true;
                if (r.value.signum() == 0) {
                    vetoMark = true;//vetoMark=命中任意 setto(0)
                }
            } else {
                BigDecimal v = r.value;
                BigDecimal effective = BigDecimal.ZERO;//封顶后的实际生效增量（带符号）
                if (v.signum() > 0) {
                    BigDecimal next = plus.add(v);
                    if (g.getCapPlus() != null && next.compareTo(g.getCapPlus()) > 0) {
                        next = g.getCapPlus();
                    }
                    effective = next.subtract(plus);
                    score = score.add(effective);
                    plus = next;
                } else if (v.signum() < 0) {
                    BigDecimal next = minus.add(v.negate());
                    if (g.getCapMinus() != null && next.compareTo(g.getCapMinus()) > 0) {
                        next = g.getCapMinus();
                    }
                    effective = next.subtract(minus).negate();
                    score = score.add(effective);
                    minus = next;
                }
                flags.add(flag(r, g, r.op, effective, v));
                if (trace != null) {
                    boolean clipped = v.abs().compareTo(effective.abs()) != 0;
                    trace.getSteps().add(TraceTexts.step("rule_add",
                            triggerDesc(r) + (clipped
                                    ? "（规则 " + v.toPlainString() + "，受组级封顶实际计入 "
                                      + effective.toPlainString() + "）"
                                    : "，计入 " + effective.toPlainString()),
                            score.subtract(effective), score));
                }
            }
        }
        //clamp[MINSCORE,MAXSCORE]（R43）：下限默认 0（不倒扣），配负数=允许组分负到该分（扣分业务）；
        //上限 MAXSCORE 空=不钳上界（03"保留 105"案）；下限恒钳（含 MAXSCORE 空时）
        BigDecimal minScore = g.getMinscore() == null ? BigDecimal.ZERO : g.getMinscore();
        if (score.compareTo(minScore) < 0) {
            if (trace != null) {
                trace.getSteps().add(TraceTexts.step("clamp_min",
                        "低于下限 " + minScore.toPlainString() + "，钳制到下限", score, minScore));
            }
            score = minScore;
        }
        if (g.getMaxscore() != null && score.compareTo(g.getMaxscore()) > 0) {
            if (trace != null) {
                trace.getSteps().add(TraceTexts.step("clamp_max",
                        "超过上限 " + g.getMaxscore().toPlainString() + "，钳制到上限",
                        score, g.getMaxscore()));
            }
            score = g.getMaxscore();
        }
        outcomes.put(g.getGrpkey(), new Outcome(plus, minus, settoMarked, vetoMark));
        return score;
    }

    /** review 规则扫描（引擎在组树求值后调一次；命中只进 flags，scopeGrpkey=null） */
    public void scanReviewRules(List<Vote> votes) {
        for (Rule r : reviewRules) {
            if (hit(r, votes)) {
                EngineOutput.VetoFlag f = flag(r, null, null, null, null);
                f.setReviewOnly(true);
                flags.add(f);
            }
        }
    }

    /**
     * 命中 flag（target=null=review 规则无作用域；triggerDesc=测试卡显影文案）。
     * op/effective 非空=规则实际执行的动作与生效值（组 pending 或 review 规则传 null）。
     */
    private EngineOutput.VetoFlag flag(Rule r, Scheme.Group target, String op,
                                       BigDecimal effective, BigDecimal configured) {
        EngineOutput.VetoFlag f = new EngineOutput.VetoFlag();
        f.setGitemId(r.gitem.getId());
        f.setScopeGrpkey(target == null ? null : target.getGrpkey());
        f.setTriggerDesc(triggerDesc(r));
        f.setReviewOnly(r.review);
        f.setVetoMark("setto".equals(op) && effective != null && effective.signum() == 0);
        f.setOp(op);
        f.setActionValue(effective);
        f.setActionValueRaw(configured);
        return f;
    }

    /** 「指标名·值名」选中「档label」/ 录入值命中[a,b]（档 label 尽力反查，查不到显原值） */
    private String triggerDesc(Rule r) {
        String valueName = r.valueKey;
        String optLabel = r.optValue;
        for (Scheme.ValueDef v : r.gitem.getValues() == null ? List.<Scheme.ValueDef>of() : r.gitem.getValues()) {
            if (r.valueKey.equals(v.getValuekey())) {
                valueName = StringUtils.isBlank(v.getName()) ? r.valueKey : v.getName();
                if (v.getOptions() != null) {
                    for (Scheme.OptionDef o : v.getOptions()) {
                        if (r.optValue != null && r.optValue.equals(o.getValue())) {
                            optLabel = StringUtils.isBlank(o.getLabel()) ? r.optValue : o.getLabel();
                        }
                    }
                }
                break;
            }
        }
        String ind = indName(r.gitem);
        if ("number".equals(r.triggerType)) {
            String lo = r.min == null ? "不限" : r.min.toPlainString();
            String hi = r.max == null ? "不限" : r.max.toPlainString();
            return "「" + ind + "·" + valueName + "」录入值命中区间[" + lo + "," + hi + "]";
        }
        return "「" + ind + "·" + valueName + "」选中「" + optLabel + "」";
    }

    private static String indName(Scheme.Gitem gi) {
        return StringUtils.isBlank(gi.getIndname()) ? gi.getIndkey() : gi.getIndname();
    }

    /** grpkey → 执行结果（无记录=未途经组，按全零处置） */
    public Outcome outcome(String grpkey) {
        Outcome o = outcomes.get(grpkey);
        return o == null ? ZERO : o;
    }

    public List<EngineOutput.VetoFlag> flags() {
        return flags;
    }

    public List<String> brokenNames() {
        return brokenNames;
    }
}
