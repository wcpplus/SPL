package org.farm2.perf.engine.score;

import org.farm2.perf.engine.PerfEngines;
import org.farm2.perf.engine.PerfEnvBuilder;
import org.farm2.perf.engine.expr.PerfFormulaTracer;
import org.farm2.perf.engine.model.CalcTrace;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.Vote;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ③指标项分求值（P3 九步③，R13 覆盖优先）：一张票在一个评价组内各挂接指标的项分。
 *
 * <ul>
 *   <li>expr 行模板：RowFolder 已产出 {@link RowFolder#EXPR_SCORE}，即项分；</li>
 *   <li>无公式得分四态：单数字=录入值、单选项=档分（②已在 fold 归约）；</li>
 *   <li>有 SCOREFORMULA（挂接覆盖非空优先，否则指标库公式）：跨指标坐标引用同组他指标值，
 *       公式引用图按第四段 indkey 建边，环→IllegalStateException（静态校验 E5+2 已拦，引擎兜底）。</li>
 * </ul>
 *
 * @author farm2-perf
 */
public class ItemScoreEvaluator {

    /** 五段式 {grp.unit.item.INDKEY.VALUEKEY[.attr]} 捕获 INDKEY.VALUEKEY[.attr] */
    private static final Pattern ITEM_REF =
            Pattern.compile("\\{grp\\.unit\\.item\\.([a-z0-9_]+)\\.([a-z0-9_]+)(?:\\.([a-z]+))?}");

    private final RowFolder folder = new RowFolder();

    /** 单组单票求值结果：gitemId → 项分；indkeyOf 反查。R47：tc 非空时产出指标项留痕 */
    public Result evaluateGroupVote(Scheme scheme, Scheme.Group group, Vote vote,
                                    Map<String, BigDecimal> params, BigDecimal coef,
                                    TraceCollector tc, int seq) {
        List<Scheme.Gitem> gitems = scheme.gitemsByGroup.getOrDefault(group.getId(), List.of());
        Map<String, Vote.ItemVote> voteByGitem = new HashMap<>();
        for (Vote.ItemVote iv : vote.getItems()) {
            if (iv.getGitemId() != null) {
                voteByGitem.put(iv.getGitemId(), iv);
            }
        }

        //第一步：各 gitem 塌缩值（fold）
        Map<String, Map<String, BigDecimal>> folded = new LinkedHashMap<>();
        Map<String, Map<String, Map<String, BigDecimal>>> attrsByGitem = new LinkedHashMap<>();
        for (Scheme.Gitem g : gitems) {
            Vote.ItemVote iv = voteByGitem.get(g.getId());
            List<Vote.RowValue> rows = iv == null ? List.of() : iv.getRows();
            Map<String, List<Vote.RowValue>> echoByUnit = iv == null ? null : iv.getEchoRowsByUnit();
            folded.put(g.getId(), folder.fold(g, rows, echoByUnit, tc, vote.getUnitId(), seq));
            attrsByGitem.put(g.getId(), TargetAttrs.parse(g.getTargetjson()));
        }

        //引用图（按公式第四段 indkey）查环
        Map<String, String> indkeyByGitem = new LinkedHashMap<>();
        for (Scheme.Gitem g : gitems) {
            indkeyByGitem.put(g.getId(), g.getIndkey());
        }
        checkNoCycle(gitems, indkeyByGitem);

        //第二步：逐项分
        Map<String, BigDecimal> itemScore = new LinkedHashMap<>();
        for (Scheme.Gitem g : gitems) {
            Map<String, BigDecimal> values = folded.get(g.getId());
            BigDecimal score;
            if (values.containsKey(RowFolder.EXPR_SCORE)) {
                score = values.get(RowFolder.EXPR_SCORE);
            } else {
                String formula = effectiveFormula(g);
                if (formula != null && !formula.isBlank()) {
                    score = evalFormula(g, formula, values, gitems, folded, attrsByGitem,
                            params, coef, tc, seq, vote.getUnitId());
                } else {
                    score = singleValue(g, values);
                    //R47：直录/选项映射留痕由 RowFolder 建好，此处回填最终项分
                    CalcTrace t = tc == null ? null : tc.itemTrace(vote.getUnitId(), seq, g.getId());
                    if (t != null) {
                        t.setScore(score);
                    }
                }
            }
            itemScore.put(g.getId(), score);
        }
        //F7-S2：塌缩值映射随结果带出，供票内汇总公式装配 {val.indkey.valuekey} 环境（数字/选项档分）
        return new Result(itemScore, indkeyByGitem, folded);
    }

    /** R13：挂接覆盖列非空优先，否则指标库公式 */
    private String effectiveFormula(Scheme.Gitem g) {
        if (g.getScoreFormulaOverride() != null && !g.getScoreFormulaOverride().isBlank()) {
            return g.getScoreFormulaOverride();
        }
        return g.getIndicator() == null ? null : g.getIndicator().getScoreformula();
    }

    /** 无公式单值：数字录入值或选项档分（fold 已归约为单键；佐证值 R27 起不计入计分值） */
    private BigDecimal singleValue(Scheme.Gitem g, Map<String, BigDecimal> values) {
        Map<String, BigDecimal> scoring = new LinkedHashMap<>();
        Set<String> assistKeys = new LinkedHashSet<>();
        if (g.getValues() != null) {
            for (Scheme.ValueDef vd : g.getValues()) {
                if (vd.isAssist()) {
                    assistKeys.add(vd.getValuekey());
                }
            }
        }
        for (Map.Entry<String, BigDecimal> e : values.entrySet()) {
            if (!assistKeys.contains(e.getKey())) {
                scoring.put(e.getKey(), e.getValue());
            }
        }
        if (scoring.isEmpty()) {
            return null;//纯佐证（或无值）不计分
        }
        if (scoring.size() == 1) {
            return scoring.values().iterator().next();
        }
        //多计分值无公式：保存期硬拦（得分四态），到这属数据异常
        throw new IllegalStateException("指标「" + g.getIndname() + "」有多个计分值却无得分公式（保存期应拦截）");
    }

    private BigDecimal evalFormula(Scheme.Gitem own, String formula,
                                   Map<String, BigDecimal> ownValues,
                                   List<Scheme.Gitem> all,
                                   Map<String, Map<String, BigDecimal>> folded,
                                   Map<String, Map<String, Map<String, BigDecimal>>> attrsByGitem,
                                   Map<String, BigDecimal> params, BigDecimal coef,
                                   TraceCollector tc, int seq, String unitId) {
        //peer：同组他指标按 indkey 索引的值映射
        Map<String, Map<String, BigDecimal>> peerValues = new LinkedHashMap<>();
        Map<String, Map<String, Map<String, BigDecimal>>> peerAttrs = new LinkedHashMap<>();
        for (Scheme.Gitem g : all) {
            if (g.getId().equals(own.getId())) {
                continue;
            }
            peerValues.put(g.getIndkey(), folded.get(g.getId()));
            peerAttrs.put(g.getIndkey(), attrsByGitem.get(g.getId()));
        }
        Map<String, Object> env = PerfEnvBuilder.scoreFormula(
                own.getIndkey(), ownValues, attrsByGitem.get(own.getId()),
                peerValues, peerAttrs, params, coef);
        Object r;
        try {
            r = PerfEngines.get().evaluate(formula, env);
        } catch (RuntimeException ex) {
            //缺数语义（R28，对齐 R23④/R24 组公式口径）：公式引用的录入值缺失（未填/换挂接后旧票
            //gitemId 失联/fold 为空）→ null 参与算术抛栈 → 本项无分 null，上层 pending/偏差告警承接；
            //严禁 trycalc 因缺数 500（真机案例：重挂指标+覆盖公式 value+qty_score+quality_score，
            //旧样本全失联 → Could not add null,null）
            //R47：执行失败也产出实例化串，缺失坐标在串中显〈未出分〉
            if (tc != null) {
                CalcTrace t = tc.itemTrace(unitId, seq, own.getId());
                if (t != null) {
                    t.setMechanism("score_formula");
                    t.setMechanismName("指标得分公式");
                    // 从 fold 阶段的直录/映射留痕升级为公式机制时，清掉简单定义式，避免与公式原文重复展示
                    t.setFormulaTemplate(null);
                    t.setExpression(null);
                    t.setFormula(formula);
                    t.setFormulaBound(PerfFormulaTracer.bind(formula, env));
                    // 成员整体替换为公式坐标成员（清掉 fold 临时成员），缺失坐标标未出分辅助定位失败原因
                    t.getMembers().clear();
                    t.getMembers().addAll(ScoreFormulaMembers.build(formula, env, all));
                    t.setScore(null);
                    t.getNotes().add("公式执行失败：" + ex.getMessage());
                }
            }
            return null;
        }
        BigDecimal result = PerfEnvBuilder.toDecimal(r);
        if (tc != null) {
            //R47：升级为公式机制——成员整体替换为公式坐标成员（fold 阶段的直录临时成员清除），
            //一坐标一行、与公式变量一一对应；公式如何组装数据同时看实例化串
            CalcTrace t = tc.itemTrace(unitId, seq, own.getId());
            if (t != null) {
                t.setMechanism("score_formula");
                t.setMechanismName("指标得分公式");
                // 成功路径同样要从直录/映射简单定义式升级，避免与真正的自定义公式重复展示
                t.setFormulaTemplate(null);
                t.setExpression(null);
                t.setFormula(formula);
                t.setFormulaBound(PerfFormulaTracer.bind(formula, env));
                t.getMembers().clear();
                t.getMembers().addAll(ScoreFormulaMembers.build(formula, env, all));
                t.setScore(result);
            }
        }
        return result;
    }

    /** 按公式引用的第四段 indkey 建组内引用图，有环抛错 */
    private void checkNoCycle(List<Scheme.Gitem> gitems, Map<String, String> indkeyByGitem) {
        Map<String, String> gitemByIndkey = new LinkedHashMap<>();
        indkeyByGitem.forEach((gid, indkey) -> gitemByIndkey.put(indkey, gid));
        //邻接：gitemId → 被引 gitemId
        Map<String, List<String>> adj = new LinkedHashMap<>();
        for (Scheme.Gitem g : gitems) {
            adj.put(g.getId(), new ArrayList<>());
            String formula = effectiveFormula(g);
            if (formula == null) {
                continue;
            }
            Matcher m = ITEM_REF.matcher(formula);
            while (m.find()) {
                String refIndkey = m.group(1);
                if (refIndkey.equals(g.getIndkey())) {
                    continue;
                }
                String refGid = gitemByIndkey.get(refIndkey);
                if (refGid != null) {
                    adj.get(g.getId()).add(refGid);
                }
            }
        }
        //DFS 三色
        Map<String, Integer> color = new HashMap<>();//0白 1灰 2黑
        for (String gid : adj.keySet()) {
            color.put(gid, 0);
        }
        for (String gid : adj.keySet()) {
            if (color.get(gid) == 0 && hasCycleDfs(gid, adj, color)) {
                throw new IllegalStateException("指标得分公式存在跨指标循环引用，环起点挂接 " + gid);
            }
        }
    }

    private boolean hasCycleDfs(String gid, Map<String, List<String>> adj, Map<String, Integer> color) {
        color.put(gid, 1);
        for (String next : adj.getOrDefault(gid, List.of())) {
            Integer c = color.get(next);
            if (c != null && c == 1) {
                return true;
            }
            if (c != null && c == 0 && hasCycleDfs(next, adj, color)) {
                return true;
            }
        }
        color.put(gid, 2);
        return false;
    }

    /**
     * gitemId→项分；indkeyByGitem=gitemId→indkey；
     * foldedByGitem=gitemId→塌缩值映射（valuekey→数字/选项档分；F7-S2 供 val 坐标装配）。
     */
    public record Result(Map<String, BigDecimal> itemScore,
                         Map<String, String> indkeyByGitem,
                         Map<String, Map<String, BigDecimal>> foldedByGitem) {
    }
}
