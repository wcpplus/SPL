package org.farm2.perf.engine.score;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.engine.PerfEngines;
import org.farm2.perf.engine.PerfEnvBuilder;
import org.farm2.perf.engine.aggr.BigDecimalMath;
import org.farm2.perf.engine.expr.PerfFormulaTracer;
import org.farm2.perf.engine.model.CalcTrace;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.Vote;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ①动态行塌缩 + ②档分归约（P3 九步①②）。
 * 产出每个指标项在一张票上的"塌缩后值映射"：数字值=行间聚合标量，选项值=档分标量。
 *
 * @author farm2-perf
 */
public class RowFolder {

    /** 动态行聚合配置 */
    public record AggrConf(boolean expr, String fn, String tpl) {
        static AggrConf parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return new AggrConf(false, null, null);
            }
            String t = raw.trim();
            if (!t.startsWith("{")) {
                return new AggrConf(false, t, null);
            }
            JSONObject o = JSON.parseObject(t);
            return new AggrConf(true, o.getString("aggr"), o.getString("tpl"));
        }
    }

    /**
     * 塌缩一张票的一个指标项所有行为单值映射（valuekey→BigDecimal）。
     * 选项型值归约为档分；数字型值按 AGGRFUNC 行间聚合；expr 模式产出合成项分挂 EXPR_SCORE 键。
     * echoByUnit=回显源单元 UNITKEY→（前排已提交票）同一指标的行，供行模板
     * {echo.单元key.x}/{echo.单元key.rows.x.fn} 取值；恰一个源时可用简写 {echo.x}/{echo.rows.x.fn}（可空）。
     */
    public Map<String, BigDecimal> fold(Scheme.Gitem gitem, List<Vote.RowValue> rows,
                                        Map<String, List<Vote.RowValue>> echoByUnit) {
        return fold(gitem, rows, echoByUnit, null, null, -1);
    }

    /**
     * R47：留痕重载（tc 非空=试算，逐指标产出 item 阶段 CalcTrace，注册进收集器供求值器补全）。
     */
    public Map<String, BigDecimal> fold(Scheme.Gitem gitem, List<Vote.RowValue> rows,
                                        Map<String, List<Vote.RowValue>> echoByUnit,
                                        TraceCollector tc, String unitId, int seq) {
        List<Vote.RowValue> safeRows = rows == null ? List.of() : rows;
        boolean dynamic = "1".equals(gitem.getDynamicadd());
        AggrConf conf = AggrConf.parse(gitem.getAggrfunc());
        Map<String, Map<String, BigDecimal>> attrs = TargetAttrs.parse(gitem.getTargetjson());

        //expr 模式：每行先算 tpl 得映射值，再按 fn 行间聚合，直接产出合成项分
        if (conf.expr()) {
            //行间聚合变量 {rows.<值key>.sum/avg/max/min}：从所有行的原始录入值预算（与行模板结果无关，无循环依赖）
            Map<String, Map<String, BigDecimal>> rowsAgg = precomputeRowAggregates(gitem, safeRows);
            List<BigDecimal> mapped = new ArrayList<>();
            boolean tracing = tc != null && tc.enabled();
            CalcTrace trace = tracing ? baseItemTrace(gitem, unitId, seq) : null;
            if (trace != null) {
                trace.setMechanism("row_expr");
                trace.setMechanismName("动态行模板");
                trace.setFormula(conf.tpl());
            }
            //逐行实例化串（R47）：每行一份占位符替换后的模板，缺失坐标显〈未出分〉；
            //求值失败的行同样绑定，缺数原因在 formulaBound 与 notes 两处都可核对
            List<String> boundLines = new ArrayList<>();
            int rowNo = 0;
            for (Vote.RowValue r : safeRows) {
                rowNo++;
                Map<String, Object> env = new LinkedHashMap<>(
                        PerfEnvBuilder.row(gitem, r.getValues(), attrs));
                env.put("rows", rowsAgg);
                //行序号对齐（rowNo 从 1 起，方法内转 0 基下标）：跨单元 dynitem ID 不同，不按 ID 配对
                env.put("echo", echoEnv(gitem, rowNo - 1, echoByUnit));
                if (trace != null) {
                    boundLines.add("行 " + rowNo + rowLabel(r) + "："
                            + PerfFormulaTracer.bind(conf.tpl(), env));
                }
                Object v;
                try {
                    v = PerfEngines.get().evaluate(conf.tpl(), env);
                } catch (RuntimeException ex) {
                    //缺数语义（R28）：行表达式引用的值缺失（null 参与算术）→ 该行不计入聚合，不抛栈
                    if (trace != null) {
                        trace.getNotes().add("行 " + rowNo + rowLabel(r) + " 引用缺失未计入（"
                                + ex.getMessage() + "）");
                    }
                    continue;
                }
                if (v == null) {
                    continue;
                }
                BigDecimal bd = toBd(v);
                mapped.add(bd);
                if (trace != null) {
                    trace.getNotes().add("行 " + rowNo + rowLabel(r) + "："
                            + PerfFormulaTracer.bind(conf.tpl(), env) + " = " + bd.toPlainString());
                    trace.getMembers().add(TraceTexts.member(
                            "行 " + rowNo + rowLabel(r), null, bd, null, false));
                }
            }
            BigDecimal score = aggregate(conf.fn(), mapped);
            if (trace != null) {
                if (!boundLines.isEmpty()) {
                    trace.setFormulaBound(String.join("\n", boundLines));
                }
                trace.setExpression(aggrExpr(conf.fn(), trace.getMembers(), score));
                trace.setScore(score);
                tc.register(trace);
            }
            Map<String, BigDecimal> out = new LinkedHashMap<>();
            out.put(EXPR_SCORE, score);
            return out;
        }

        //非动态：单值行（NONE）直接归约
        if (!dynamic || safeRows.size() <= 1) {
            Vote.RowValue r = safeRows.isEmpty() ? new Vote.RowValue() : safeRows.get(0);
            Map<String, BigDecimal> reduced = reduceRow(gitem, r);
            if (tc != null && tc.enabled()) {
                traceSingleRow(gitem, unitId, seq, r, reduced, tc);
            }
            return reduced;
        }

        //动态裸聚合：对每个计分值在行间聚合
        Map<String, List<BigDecimal>> byKey = new LinkedHashMap<>();
        for (Vote.RowValue r : safeRows) {
            Map<String, BigDecimal> one = reduceRow(gitem, r);
            one.forEach((k, v) -> byKey.computeIfAbsent(k, x -> new ArrayList<>()).add(v));
        }
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        byKey.forEach((k, list) -> out.put(k, aggregate(conf.fn(), list)));
        if (tc != null && tc.enabled()) {
            traceDynamicAggregate(gitem, unitId, seq, safeRows, conf, out, tc);
        }
        return out;
    }

    /*---------------- R47 指标项留痕 ----------------*/

    private CalcTrace baseItemTrace(Scheme.Gitem gitem, String unitId, int seq) {
        CalcTrace t = new CalcTrace();
        t.setStage("item");
        t.setGroupId(gitem.getGroupId());
        t.setUnitId(unitId);
        t.setSeq(seq);
        t.setGitemId(gitem.getId());
        return t;
    }

    /** 单行（静态指标）：数字直录 / 选项映射档分，成员逐值记录 */
    private void traceSingleRow(Scheme.Gitem gitem, String unitId, int seq,
                                Vote.RowValue row, Map<String, BigDecimal> reduced, TraceCollector tc) {
        CalcTrace t = baseItemTrace(gitem, unitId, seq);
        Map<String, String> optionScores = optionScoreMap(gitem);
        boolean anyOption = false;
        String sourceName = null;
        String selectedLabel = null;
        if (gitem.getValues() != null) {
            for (Scheme.ValueDef vd : gitem.getValues()) {
                Object raw = row.getValues() == null ? null : row.getValues().get(vd.getValuekey());
                if (raw == null || vd.isAssist()) {
                    continue;
                }
                if ("11".equals(vd.getValuetype())) {
                    anyOption = true;
                    String opt = raw.toString();
                    BigDecimal mapped = reduced.get(vd.getValuekey());
                    String label = optionLabel(vd, opt);
                    if (sourceName == null) {
                        sourceName = vd.getName();
                        selectedLabel = label;
                    }
                    CalcTrace.Member m = TraceTexts.member(
                            vd.getName() + "·" + label, null, mapped, null, mapped == null);
                    t.getMembers().add(m);
                    if (mapped != null) {
                        t.getNotes().add("选项「" + label + "」映射档分 " + mapped.toPlainString()
                                + (optionScores.containsKey(vd.getValuekey() + "|" + opt) ? "" : "（档分缺失，本值不计分）"));
                    }
                } else if ("3".equals(vd.getValuetype())) {
                    if (sourceName == null) {
                        sourceName = vd.getName();
                    }
                    CalcTrace.Member m = TraceTexts.member(vd.getName(), null,
                            PerfEnvBuilder.toDecimal(raw), null, false);
                    t.getMembers().add(m);
                }
            }
        }
        if (t.getMembers().isEmpty()) {
            t.setMechanism("none");
            t.setMechanismName("无计分值（未填/纯佐证），本项不出分");
            t.setScore(null);
        } else if (anyOption) {
            t.setMechanism("option_map");
            t.setMechanismName("选项映射档分");
        } else {
            t.setMechanism("direct_number");
            t.setMechanismName("数字直录");
        }
        if (!t.getMembers().isEmpty()) {
            BigDecimal value = t.getMembers().get(0).getValue();
            String valueText = value == null ? "〈未出分〉" : value.toPlainString();
            if (anyOption) {
                t.setFormulaTemplate("指标得分 = " + sourceName + "（所选档位的映射分）");
                t.setExpression(sourceName + "「" + selectedLabel + "」 → " + valueText);
            } else {
                t.setFormulaTemplate("指标得分 = " + sourceName + "（录入值）");
                t.setExpression("指标得分 = " + valueText);
            }
        }
        tc.register(t);
    }

    /** 动态指标裸聚合留痕：每行每计分值一个成员，机制=行间聚合函数 */
    private void traceDynamicAggregate(Scheme.Gitem gitem, String unitId, int seq,
                                       List<Vote.RowValue> rows, AggrConf conf,
                                       Map<String, BigDecimal> out, TraceCollector tc) {
        CalcTrace t = baseItemTrace(gitem, unitId, seq);
        t.setMechanism("row_aggr");
        t.setMechanismName("动态行间聚合（" + aggrName(conf.fn()) + "）");
        int rowNo = 0;
        for (Vote.RowValue r : rows) {
            rowNo++;
            Map<String, BigDecimal> one = reduceRow(gitem, r);
            for (Map.Entry<String, BigDecimal> e : one.entrySet()) {
                Scheme.ValueDef vd = findValue(gitem, e.getKey());
                String name = "行 " + rowNo + rowLabel(r) + "·" + (vd == null ? e.getKey() : vd.getName());
                t.getMembers().add(TraceTexts.member(name, null, e.getValue(), null, false));
            }
        }
        BigDecimal score = out.values().stream().findFirst().orElse(null);
        t.setExpression(aggrExpr(conf.fn(), t.getMembers(), score));
        t.setScore(score);
        tc.register(t);
    }

    private String aggrExpr(String fn, List<CalcTrace.Member> members, BigDecimal result) {
        return switch (fn == null ? "sum" : fn) {
            case "avg" -> TraceTexts.avgExpr(members, result);
            case "max", "min" -> aggrName(fn) + "（" + members.size() + " 行）"
                    + (result == null ? "" : " = " + result.toPlainString());
            default -> TraceTexts.sumExpr(members, result);
        };
    }

    private String aggrName(String fn) {
        return switch (fn == null ? "sum" : fn) {
            case "avg" -> "平均";
            case "max" -> "最大";
            case "min" -> "最小";
            default -> "求和";
        };
    }

    private String rowLabel(Vote.RowValue r) {
        return r.getDynId() == null || "NONE".equals(r.getDynId()) ? "" : "（" + r.getDynId() + "）";
    }

    private Scheme.ValueDef findValue(Scheme.Gitem gitem, String valuekey) {
        if (gitem.getValues() == null) {
            return null;
        }
        return gitem.getValues().stream().filter(v -> valuekey.equals(v.getValuekey())).findFirst().orElse(null);
    }

    private String optionLabel(Scheme.ValueDef vd, String opt) {
        if (vd.getOptions() != null) {
            for (Scheme.OptionDef o : vd.getOptions()) {
                if (opt.equals(o.getValue())) {
                    return StringUtils.isBlank(o.getLabel()) ? opt : o.getLabel();
                }
            }
        }
        return opt;
    }

    /** 单行归约：数字值原样、选项值映射档分 */
    private Map<String, BigDecimal> reduceRow(Scheme.Gitem gitem, Vote.RowValue row) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        if (gitem.getValues() == null) {
            return out;
        }
        Map<String, String> optionScores = optionScoreMap(gitem);
        for (Scheme.ValueDef vd : gitem.getValues()) {
            Object raw = row.getValues() == null ? null : row.getValues().get(vd.getValuekey());
            if (raw == null) {
                continue;
            }
            if ("3".equals(vd.getValuetype())) {
                out.put(vd.getValuekey(), toBd(raw));
            } else if ("11".equals(vd.getValuetype())) {
                String opt = raw.toString();
                String score = optionScores.get(vd.getValuekey() + "|" + opt);
                if (score != null) {
                    out.put(vd.getValuekey(), new BigDecimal(score));
                }
            }
        }
        return out;
    }

    /** valuekey → (opt_value → 档分)：MAPJSON 覆盖优先，否则指标 OPTIONS 默认分 */
    private Map<String, String> optionScoreMap(Scheme.Gitem gitem) {
        Map<String, String> optScore = new LinkedHashMap<>();
        //指标层默认档分
        if (gitem.getValues() != null) {
            for (Scheme.ValueDef vd : gitem.getValues()) {
                if ("11".equals(vd.getValuetype()) && vd.getOptions() != null) {
                    for (Scheme.OptionDef o : vd.getOptions()) {
                        if (o.getScore() != null) {
                            optScore.put(vd.getValuekey() + "|" + o.getValue(), o.getScore().toPlainString());
                        }
                    }
                }
            }
        }
        //挂接层 MAPJSON 覆盖
        JSONObject map = gitem.getMapjson() == null || gitem.getMapjson().isBlank()
                ? null : JSON.parseObject(gitem.getMapjson());
        if (map != null) {
            for (String vk : map.keySet()) {
                JSONObject opts = map.getJSONObject(vk);
                if (opts == null) {
                    continue;
                }
                for (String opt : opts.keySet()) {
                    JSONObject oo = opts.getJSONObject(opt);
                    if (oo != null && oo.get("score") != null) {
                        optScore.put(vk + "|" + opt, oo.get("score").toString());
                    }
                }
            }
        }
        //转成直接可查的 valuekey|opt→BigDecimal 在 reduceRow 用字符串键
        return optScore;
    }

    /**
     * 多源回显环境（P4-echo）：每源单元一个嵌套 Map
     * {@code {self:{weight:同行值, rows:{weight:{sum,avg,max,min}}}, boss:{…}}}，
     * 行模板 {echo.单元key.x}/{echo.单元key.rows.x.fn}；入参按单元位次升序，
     * 简写 {echo.x}/{echo.rows.x.fn} 平铺职次最近源（最后一个 entry），平铺只补不存在的键防撞名。
     * 前排打底值已由 TicketNormalizer 合并进票行 values，{row.x}/{rows.x.fn} 天然可见；
     * echo 环境仅服务显式取前排原值（含同值本单元也填、需对比前排的场景）。
     * 对齐口径=行序号 rowIdx（票行已按 dynitem SORTCODE 排序）：跨单元动态行 ID 各自独立，
     * 按 DYNID 配对在正式运行期恒失败，源行不足时下标越界=该源本行无值。
     */
    private Map<String, Object> echoEnv(Scheme.Gitem gitem, int rowIdx,
                                        Map<String, List<Vote.RowValue>> echoByUnit) {
        Map<String, Object> echo = new LinkedHashMap<>();
        if (echoByUnit == null || echoByUnit.isEmpty()) {
            return echo;
        }
        Map<String, Object> nearest = null;
        for (Map.Entry<String, List<Vote.RowValue>> e : echoByUnit.entrySet()) {
            List<Vote.RowValue> sourceRows = e.getValue() == null ? List.of() : e.getValue();
            Map<String, Object> unitEnv = new LinkedHashMap<>();
            Vote.RowValue peer = rowIdx < sourceRows.size() ? sourceRows.get(rowIdx) : null;
            if (peer != null && gitem.getValues() != null) {
                for (Scheme.ValueDef vd : gitem.getValues()) {
                    if (!"3".equals(vd.getValuetype())) {
                        continue;
                    }
                    Object raw = peer.getValues() == null ? null : peer.getValues().get(vd.getValuekey());
                    if (raw != null) {
                        unitEnv.put(vd.getValuekey(), toBd(raw));
                    }
                }
            }
            //该源票行间聚合（嵌套 rows 键，与同行值隔离）
            unitEnv.put("rows", precomputeRowAggregates(gitem, sourceRows));
            echo.put(e.getKey(), unitEnv);
            nearest = unitEnv;
        }
        //简写平铺：职次最近源（入参按位次升序，最后一个）；只补键防与源单元标识撞名
        if (nearest != null) {
            for (Map.Entry<String, Object> en : nearest.entrySet()) {
                echo.putIfAbsent(en.getKey(), en.getValue());
            }
        }
        return echo;
    }

    /** 无回显源的折叠（兼容调用） */
    public Map<String, BigDecimal> fold(Scheme.Gitem gitem, List<Vote.RowValue> rows) {
        return fold(gitem, rows, null);
    }

    /**
     * 行间聚合预算（{@code {rows.weight.sum}} 形态）：按数字值 key 收集所有行的非空原始值，
     * 产出 valuekey → (sum/avg/max/min → BigDecimal)。空集：sum=0，avg/max/min=null（缺数语义）。
     */
    private Map<String, Map<String, BigDecimal>> precomputeRowAggregates(
            Scheme.Gitem gitem, List<Vote.RowValue> rows) {
        Map<String, List<BigDecimal>> byKey = new LinkedHashMap<>();
        if (gitem.getValues() != null) {
            for (Scheme.ValueDef vd : gitem.getValues()) {
                if (!"3".equals(vd.getValuetype())) {
                    continue;
                }
                List<BigDecimal> vals = new ArrayList<>();
                for (Vote.RowValue r : rows) {
                    Object raw = r.getValues() == null ? null : r.getValues().get(vd.getValuekey());
                    if (raw == null) {
                        continue;
                    }
                    vals.add(toBd(raw));
                }
                byKey.put(vd.getValuekey(), vals);
            }
        }
        Map<String, Map<String, BigDecimal>> agg = new LinkedHashMap<>();
        byKey.forEach((key, vals) -> {
            Map<String, BigDecimal> fns = new LinkedHashMap<>();
            fns.put("sum", vals.isEmpty() ? BigDecimal.ZERO : BigDecimalMath.sum(vals));
            fns.put("avg", vals.isEmpty() ? null : BigDecimalMath.avg(vals));
            fns.put("max", vals.isEmpty() ? null : BigDecimalMath.max(vals));
            fns.put("min", vals.isEmpty() ? null : BigDecimalMath.min(vals));
            agg.put(key, fns);
        });
        return agg;
    }

    private BigDecimal aggregate(String fn, List<BigDecimal> list) {
        return switch (fn == null ? "sum" : fn) {
            case "avg" -> BigDecimalMath.avg(list);
            case "max" -> BigDecimalMath.max(list);
            case "min" -> BigDecimalMath.min(list);
            default -> BigDecimalMath.sum(list);
        };
    }

    static BigDecimal toBd(Object v) {
        return PerfEnvBuilder.toDecimal(v);
    }

    /** expr 模式合成项分的映射键 */
    public static final String EXPR_SCORE = "__expr_score__";
}
