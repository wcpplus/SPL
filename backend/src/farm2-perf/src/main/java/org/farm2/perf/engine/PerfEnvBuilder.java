package org.farm2.perf.engine;

import org.farm2.perf.engine.model.Scheme;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 五套 env 分步组装（P3 §7；同名根在不同步骤形状不同，禁止一个 env 走天下）。
 * 叶值一律 BigDecimal（档分/数字），保留根名全局唯一（grp/ind/param/sheet/row/node/rank）。
 * F2 实现：row（F0 行模板）、③SCOREFORMULA、④FORMULA_ITEM、⑥FORMULA；⑨分档树 env 随 F4。
 *
 * @author farm2-perf
 */
public final class PerfEnvBuilder {

    private PerfEnvBuilder() {
    }

    /**
     * F0 行模板 env：坐标 {row.valuekey}（行内数字值标量）与 {row.valuekey.attr}
     * （挂接级三级目标值，平铺为 valuekey.targetval 等）；只放本指标数字值。
     */
    public static Map<String, Object> row(Scheme.Gitem gitem, Map<String, Object> rowValues,
                                         Map<String, Map<String, BigDecimal>> attrs) {
        Map<String, Object> flat = new LinkedHashMap<>();
        for (Scheme.ValueDef v : gitem.getValues()) {
            if (!"3".equals(v.getValuetype())) {
                continue;
            }
            Object val = rowValues == null ? null : rowValues.get(v.getValuekey());
            flat.put(v.getValuekey(), toDecimal(val));
            Map<String, BigDecimal> a = attrs == null ? null : attrs.get(v.getValuekey());
            if (a != null) {
                a.forEach((attrKey, attrVal) -> flat.put(v.getValuekey() + "." + attrKey, attrVal));
            }
        }
        return Map.of("row", flat);
    }

    /**
     * ③ SCOREFORMULA：{grp:{unit:{item:{indkey:{valuekey:档分/数字, targetval…}}}}}。
     *
     * @param unitLiteral 固定 "unit"（坐标字面轴）
     * @param itemLiteral 固定 "item"
     * @param ownValues   当前指标塌缩后的值（valuekey→档分 BigDecimal；选项已归约为档分）
     * @param ownAttrs    当前指标三级目标值
     * @param peerValues  同组他指标（跨指标引用）：indkey → (valuekey→档分/值)
     */
    public static Map<String, Object> scoreFormula(
            String ownIndkey, Map<String, BigDecimal> ownValues,
            Map<String, Map<String, BigDecimal>> ownAttrs,
            Map<String, Map<String, BigDecimal>> peerValues,
            Map<String, Map<String, Map<String, BigDecimal>>> peerAttrs,
            Map<String, BigDecimal> params, BigDecimal coef) {
        Map<String, Object> items = new LinkedHashMap<>();
        if (peerValues != null) {
            for (Map.Entry<String, Map<String, BigDecimal>> e : peerValues.entrySet()) {
                if (!e.getKey().equals(ownIndkey)) {
                    items.put(e.getKey(), withAttrs(e.getValue(), peerAttrs == null ? null : peerAttrs.get(e.getKey())));
                }
            }
        }
        items.put(ownIndkey, withAttrs(ownValues, ownAttrs));
        Map<String, Object> env = baseEnv(params, coef);
        env.put("grp", Map.of("unit", Map.of("item", items)));
        return env;
    }

    private static Map<String, Object> withAttrs(Map<String, BigDecimal> values,
                                                Map<String, Map<String, BigDecimal>> attrs) {
        Map<String, Object> m = new LinkedHashMap<>(values == null ? Map.of() : values);
        if (attrs != null) {
            for (Map.Entry<String, Map<String, BigDecimal>> e : attrs.entrySet()) {
                Map<String, BigDecimal> a = e.getValue();
                if (a != null) {
                    a.forEach((k, v) -> m.putIfAbsent(e.getKey() + "." + k, v));
                }
            }
        }
        return m;
    }

    /** ④ FORMULA_ITEM：{ind:{indkey:票内项分}, weight:{indkey:挂接权重},
     *  val:{indkey:{valuekey:塌缩原始值}}, param, sheet}。
     *  R45：weight 根与 ind 同键空间（本组挂接 indkey），百分制（E4 强制合计 100），未配=0。
     *  F7-S2：val 根承载 {@code {val.indkey.valuekey}} 原始值槽坐标（数字=录入值/动态行塌缩值、
     *  单选=选项档分），供跨指标多值运算；只放有值的槽，缺值键不放（引用缺失按缺数语义抛栈，
     *  不拿 0 顶替，对齐 N20）。ind/weight 仍只放参与出分的挂接。 */
    public static Map<String, Object> itemFormula(Map<String, BigDecimal> ticketItemScores,
                                                 Map<String, BigDecimal> itemWeights,
                                                 Map<String, Map<String, BigDecimal>> itemValues,
                                                 Map<String, BigDecimal> params, BigDecimal coef) {
        Map<String, Object> env = baseEnv(params, coef);
        env.put("ind", new LinkedHashMap<>(ticketItemScores));
        env.put("weight", itemWeights == null ? Map.of() : new LinkedHashMap<>(itemWeights));
        env.put("val", itemValues == null ? Map.of() : new LinkedHashMap<>(itemValues));
        return env;
    }

    /** ⑥ FORMULA 评价组：{grp:{unitkey:{total,maxscore,initscore,weight}}} */
    public static Map<String, Object> childEvalGroup(Map<String, Scheme.Unit> units,
                                                     Map<String, BigDecimal> unitTotals,
                                                     Map<String, BigDecimal> params, BigDecimal coef) {
        Map<String, Object> unitNodes = new LinkedHashMap<>();
        for (Scheme.Unit u : units.values()) {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("total", unitTotals.get(u.getId()));
            node.put("maxscore", null);
            node.put("initscore", null);
            node.put("weight", u.getWeight() == null ? BigDecimal.ZERO : u.getWeight());
            unitNodes.put(u.getUnitkey(), node);
        }
        Map<String, Object> env = baseEnv(params, coef);
        env.put("grp", unitNodes);
        return env;
    }

    /** ⑥ FORMULA 聚合/根组：{grp:{子grpkey:{total,maxscore,initscore,weight}}}；引用组传 prokey 子节点 */
    public static Map<String, Object> childAggregateGroup(Map<String, BigDecimal> childKeyToNode,
                                                         Map<String, Scheme.Group> keyToGroup,
                                                         Map<String, BigDecimal> params, BigDecimal coef) {
        Map<String, Object> childNodes = new LinkedHashMap<>();
        childKeyToNode.forEach((key, total) -> {
            Scheme.Group g = keyToGroup.get(key);
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("total", total);
            node.put("maxscore", g == null ? null : g.getMaxscore());
            node.put("initscore", g == null ? null : g.getInitscore());
            node.put("weight", g == null || g.getWeight() == null ? BigDecimal.ZERO : g.getWeight());
            childNodes.put(key, node);
        });
        Map<String, Object> env = baseEnv(params, coef);
        env.put("grp", childNodes);
        return env;
    }

    private static Map<String, Object> baseEnv(Map<String, BigDecimal> params, BigDecimal coef) {
        Map<String, Object> env = new LinkedHashMap<>();
        env.put("param", params == null ? Map.of() : new LinkedHashMap<>(params));
        env.put("sheet", Map.of("coef", coef == null ? BigDecimal.ONE : coef));
        return env;
    }

    public static BigDecimal toDecimal(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof BigDecimal bd) {
            return bd;
        }
        if (v instanceof Number n) {
            return new BigDecimal(n.toString());
        }
        try {
            return new BigDecimal(v.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
