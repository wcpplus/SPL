package org.farm2.perf.engine.score;

import org.farm2.perf.engine.model.CalcTrace;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 留痕文案工具（R47）：非公式机制的引擎生成算式与步骤追加。
 * 权重为百分制（E4：同层合计 100），加权算式显式 ÷ 权重和，未配权重补 0 与引擎同口径。
 *
 * @author farm2-perf
 */
public final class TraceTexts {

    private TraceTexts() {
    }

    /** 加权算式：(80×60 + 90×40) ÷ (60+40) = 84；分母逐项展开，与原始公式一一对应 */
    public static String weightedExpr(List<CalcTrace.Member> members, BigDecimal result) {
        StringBuilder sb = new StringBuilder("(");
        StringBuilder denominator = new StringBuilder("(");
        BigDecimal den = BigDecimal.ZERO;
        for (int i = 0; i < members.size(); i++) {
            CalcTrace.Member m = members.get(i);
            if (m.getValue() == null || m.getWeight() == null) {
                continue;
            }
            if (sb.length() > 1) {
                sb.append(" + ");
                denominator.append('+');
            }
            sb.append(num(m.getValue())).append('×').append(num(m.getWeight()));
            denominator.append(num(m.getWeight()));
            den = den.add(m.getWeight());
        }
        if (denominator.length() == 1) {
            denominator.append('0');
        }
        sb.append(") ÷ ").append(denominator.append(')'));
        if (result != null && den.signum() != 0) {
            sb.append(" = ").append(num(result));
        }
        return sb.toString();
    }

    /** 算术平均算式：(80 + 90) ÷ 2 = 85 */
    public static String avgExpr(List<CalcTrace.Member> members, BigDecimal result) {
        StringBuilder sb = new StringBuilder("(");
        int n = 0;
        for (CalcTrace.Member m : members) {
            if (m.getValue() == null) {
                continue;
            }
            if (n > 0) {
                sb.append(" + ");
            }
            sb.append(num(m.getValue()));
            n++;
        }
        sb.append(") ÷ ").append(n);
        if (result != null) {
            sb.append(" = ").append(num(result));
        }
        return sb.toString();
    }

    /** 求和算式：80 + 90 = 170 */
    public static String sumExpr(List<CalcTrace.Member> members, BigDecimal result) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (CalcTrace.Member m : members) {
            if (m.getValue() == null) {
                continue;
            }
            if (n > 0) {
                sb.append(" + ");
            }
            sb.append(num(m.getValue()));
            n++;
        }
        if (result != null) {
            sb.append(" = ").append(num(result));
        }
        return sb.toString();
    }

    /** 达标率算式：达标 3/5 × 上限 100 = 60 */
    public static String countRatioExpr(int qualified, int voters, BigDecimal maxScore, BigDecimal result) {
        String s = "达标 " + qualified + "/" + voters + " × 上限 " + num(maxScore);
        return result == null ? s : s + " = " + num(result);
    }

    /*---------------- R47 补：非公式机制的原始公式（变量坐标形式） ----------------*/

    /**
     * 加权原始公式：({grp.a.total}×{grp.a.weight} + …) ÷ ({grp.a.weight}+…)；
     * 票节点坐标域为 {ind.x}/{weight.x}。成员无坐标（单元层样本）时退回数学定义式。
     */
    public static String weightedTemplate(CalcTrace trace) {
        StringBuilder numerator = new StringBuilder("(");
        StringBuilder denominator = new StringBuilder("(");
        int n = 0;
        for (CalcTrace.Member m : trace.getMembers()) {
            if (m.getValue() == null || m.getWeight() == null) {
                continue;
            }
            String term = termOf(m);
            String weightToken = weightToken(m.getToken());
            if (n > 0) {
                numerator.append(" + ");
                denominator.append("+");
            }
            numerator.append(term).append('×').append(weightToken);
            denominator.append(weightToken);
            n++;
        }
        return numerator.append(") ÷ ").append(denominator.append(')')).toString();
    }

    /** 平均原始公式：({grp.a.total}+{grp.b.total}) ÷ 2；单元层无坐标→(样本 1+样本 2) ÷ 2 */
    public static String avgTemplate(CalcTrace trace) {
        List<String> terms = effectiveTerms(trace);
        return "(" + String.join(" + ", terms) + ") ÷ " + terms.size();
    }

    /** 求和原始公式：{grp.a.total}+{grp.b.total} */
    public static String sumTemplate(CalcTrace trace) {
        return String.join(" + ", effectiveTerms(trace));
    }

    /** 成员项：有变量坐标用坐标（组 {grp.x.total}、票 {ind.x}），否则用展示名（单元层样本 N） */
    private static String termOf(CalcTrace.Member m) {
        return m.getToken() != null ? m.getToken() : m.getName();
    }

    private static List<String> effectiveTerms(CalcTrace trace) {
        List<String> terms = new ArrayList<>();
        for (CalcTrace.Member m : trace.getMembers()) {
            if (m.getValue() == null) {
                continue;
            }
            terms.add(termOf(m));
        }
        return terms;
    }

    /** 分数坐标→同域权重坐标：票与共评组 {ind.x}→{weight.x}；普通组 {grp.x.total}→{grp.x.weight} */
    private static String weightToken(String token) {
        if (token == null) {
            return "权重";
        }
        if (token.startsWith("{ind.") && token.endsWith("}")) {
            return token.replace("{ind.", "{weight.");
        }
        if (token.endsWith(".total}")) {
            return token.substring(0, token.length() - ".total}".length()) + ".weight}";
        }
        return "权重";
    }

    public static CalcTrace.Step step(String act, String text, BigDecimal before, BigDecimal after) {
        CalcTrace.Step st = new CalcTrace.Step();
        st.setAct(act);
        st.setText(text);
        st.setBefore(before);
        st.setAfter(after);
        return st;
    }

    public static CalcTrace.Member member(String name, String token, BigDecimal value, BigDecimal weight, boolean missing) {
        CalcTrace.Member m = new CalcTrace.Member();
        m.setName(name);
        m.setToken(token);
        m.setValue(value);
        m.setWeight(weight);
        m.setMissing(missing);
        return m;
    }

    public static String num(BigDecimal v) {
        return v == null ? "—" : v.toPlainString();
    }
}
