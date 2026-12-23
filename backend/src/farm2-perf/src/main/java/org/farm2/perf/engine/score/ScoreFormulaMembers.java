package org.farm2.perf.engine.score;

import org.farm2.perf.engine.PerfEnvBuilder;
import org.farm2.perf.engine.expr.PerfFormulaTracer;
import org.farm2.perf.engine.model.CalcTrace;
import org.farm2.perf.engine.model.Scheme;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 指标得分公式（score_formula）留痕成员装配：把公式里的五段式坐标逐个解析为参与成员，
 * 与公式变量一一对应、同坐标去重（按首次出现顺序）。
 *
 * <ul>
 *   <li>名称取自方案定义：指标名·值名，带第六段属性再追加 属性中文名（与前端翻译器 ATTR_LABELS 同源）；
 *       方案中查不到的指标/值槽兜底显 key，不抛错（合法性归保存期校验闸）；</li>
 *   <li>取值走 {@link PerfFormulaTracer#lookupRaw}，与实例化串严格同源，缺失标 missing；</li>
 *   <li>权重列恒 null（指标公式成员无权重语义，权重在票/组聚合层体现）。</li>
 * </ul>
 *
 * @author farm2-perf
 */
public final class ScoreFormulaMembers {

    private ScoreFormulaMembers() {
    }

    /** 五段式 {grp.unit.item.INDKEY.VALUEKEY[.ATTR]}：INDKEY / VALUEKEY / 可选 ATTR */
    private static final Pattern ITEM_REF =
            Pattern.compile("\\{grp\\.unit\\.item\\.([a-z0-9_]+)\\.([a-z0-9_]+)(?:\\.([a-z]+))?}");

    /** 属性中文名（与前端 perf_*_formula_translate.ts ATTR_LABELS、产品三级目标值口径同源） */
    private static final Map<String, String> ATTR_NAMES = Map.of(
            "targetval", "目标值",
            "baseval", "底线值",
            "stretchval", "挑战值",
            "unit", "计量单位");

    /**
     * @param formula 用户原文公式（含花括号坐标）
     * @param env     本次求值环境（PerfEnvBuilder.scoreFormula 产物）
     * @param all     同组全部挂接指标（取名上下文）
     */
    public static List<CalcTrace.Member> build(String formula, Map<String, Object> env,
                                               List<Scheme.Gitem> all) {
        Map<String, Scheme.Gitem> gitemByIndkey = new LinkedHashMap<>();
        if (all != null) {
            for (Scheme.Gitem g : all) {
                gitemByIndkey.putIfAbsent(g.getIndkey(), g);
            }
        }
        List<CalcTrace.Member> members = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        Matcher m = ITEM_REF.matcher(formula == null ? "" : formula);
        while (m.find()) {
            String token = m.group(0);
            if (!seen.add(token)) {
                continue;
            }
            String indkey = m.group(1);
            String valuekey = m.group(2);
            String attr = m.group(3);

            Scheme.Gitem g = gitemByIndkey.get(indkey);
            String indName = g != null && g.getIndname() != null ? g.getIndname() : indkey;
            String valueName = resolveValueName(g, valuekey);
            String name = attr != null
                    ? indName + "·" + valueName + "·" + ATTR_NAMES.getOrDefault(attr, attr)
                    : indName + "·" + valueName;

            Object raw = PerfFormulaTracer.lookupRaw(token.substring(1, token.length() - 1), env);
            BigDecimal value = raw == null ? null : PerfEnvBuilder.toDecimal(raw);
            members.add(TraceTexts.member(name, token, value, null, raw == null));
        }
        return members;
    }

    /** 值槽中文名：方案定义命中用名称，否则兜底 valuekey */
    private static String resolveValueName(Scheme.Gitem g, String valuekey) {
        if (g != null && g.getValues() != null) {
            for (Scheme.ValueDef vd : g.getValues()) {
                if (valuekey.equals(vd.getValuekey())) {
                    return vd.getName();
                }
            }
        }
        return valuekey;
    }
}
