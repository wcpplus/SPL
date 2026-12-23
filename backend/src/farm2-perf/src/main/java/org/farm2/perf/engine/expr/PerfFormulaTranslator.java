package org.farm2.perf.engine.expr;

import java.util.ArrayList;
import java.util.List;

/**
 * 绩效公式翻译层（P3-F1，详设 §4.2）：用户公式文本 → Aviator 表达式。
 *
 * <p>两层语法：{@code {a.b.c}} 花括号坐标（P2 定死的变量引用层）+ 花括号外整串算术表达式（Aviator）。
 * 与 farm2-flow 的方向相反（flow 是"{}内=表达式、外=字面文本"逐占位求值），绩效公式必须整条一次编译。
 *
 * <p>两件变换：
 * <ol>
 *   <li><b>去花括号</b>：{@code {grp.u001.total}} → {@code grp.u001.total}，env 为嵌套 Map；</li>
 *   <li><b>if 门面 → 三元</b>：{@code if(cond,a,b)} → {@code (cond ? a : b)}。
 *       Aviator 中 if 是保留字（addFunction 抛 Invalid function name、裸 compile 报 if 语句语法错），
 *       且自定义函数参数预求值无法实现惰性分支（除零保护刚需）；三元由 Feature 门控但默认特性集含之。
 *       翻译用字符扫描器（正则无法处理嵌套）：跳过单双引号字符串、标识符边界判断（防 valuekey 含 _if）、
 *       顶层逗号切三段、各段递归翻译、输出整体裹括号（保 if(...)*2 优先级）。</li>
 * </ol>
 *
 * <p>本类是纯函数、线程安全（无状态）。
 *
 * @author farm2-perf
 */
public final class PerfFormulaTranslator {

    /** 变量坐标：{小写开头、小写数字下划线与点组成}（与 P2 VAR_PATTERN 同源） */
    private static final java.util.regex.Pattern VAR_PATTERN =
            java.util.regex.Pattern.compile("\\{([a-z][a-z0-9_.]*)}");

    /**
     * 值键后可挂的第六段属性（与 PerfValueType.NUMBER_VALUE_ATTRS 同源；
     * engine 包不反向依赖 utils，在此本地复刻，白名单变更须两处同改）。
     */
    private static final java.util.Set<String> VALUE_ATTRS =
            java.util.Set.of("targetval", "baseval", "stretchval", "unit");

    /** case_range 顶层调用（词法边界；字符串字面量内的同名文本由扫描器跳过） */
    private static final java.util.regex.Pattern CASE_RANGE_HEAD =
            java.util.regex.Pattern.compile("case_range\\s*\\(");

    public String translate(String userFormula) {
        if (userFormula == null) {
            throw new FormulaSyntaxException("公式为空");
        }
        //先拦变量边界（防去花括号后与相邻文本粘成合法变量名静默通过），再 if→三元，最后去花括号
        validateVarBoundary(userFormula);
        //先做 if→三元（参数内花括号坐标原样保留），再统一去花括号（属性坐标改方括号扁平键访问）
        String ternary = rewriteIf(userFormula);
        java.util.regex.Matcher m = VAR_PATTERN.matcher(ternary);
        StringBuilder out = new StringBuilder(ternary.length() + 16);
        while (m.find()) {
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(rewriteCoord(m.group(1))));
        }
        m.appendTail(out);
        return out.toString();
    }

    /**
     * 坐标去花括号后的 Aviator 形态。
     *
     * <p>三级目标值属性在 env 中以 {@code valuekey.attr} 扁平键存放（PerfEnvBuilder.withAttrs/row），
     * 点分层级访问 {@code ia.vn.targetval} 会在标量 vn 处断链取 null（探针实证），故属性坐标改
     * Aviator 方括号字符串键访问：
     * <ul>
     *   <li>五段式 {@code {grp.unit.item.INDKEY.VK.ATTR}} → {@code grp.unit.item.INDKEY['VK.ATTR']}</li>
     *   <li>行模板 {@code {row.VK.ATTR}} → {@code row['VK.ATTR']}</li>
     * </ul>
     * 其余坐标（值标量、grp/ind/weight/val/param/sheet 各域）保持点分层级。
     */
    private String rewriteCoord(String inner) {
        String[] s = inner.split("\\.");
        if (s.length == 3 && "row".equals(s[0]) && VALUE_ATTRS.contains(s[2])) {
            return "row['" + s[1] + "." + s[2] + "']";
        }
        if (s.length == 6 && "grp".equals(s[0]) && "unit".equals(s[1])
                && "item".equals(s[2]) && VALUE_ATTRS.contains(s[5])) {
            return "grp.unit.item." + s[3] + "['" + s[4] + "." + s[5] + "']";
        }
        return inner;
    }

    /**
     * 变量边界检查（2026-11-27 真机实踩补闸）：{@code {x}} 的紧前/紧后字符不得是标识符字符
     * （字母/数字/下划线，含中文）或另一个 '{'。否则去花括号后会与相邻文本粘成合法变量名——
     * 如 {@code {rank}111x} 译成 {@code rank111x}、{@code {a}{b}} 译成 {@code ab}，
     * Aviator 编译静默通过、运行期取 nil 条件恒假，错得无声无息。变量只能与运算符、空格、
     * 括号、逗号等相邻；引号字符串内的花括号文本不是变量引用，跳过。
     */
    public void validateVarBoundary(String userFormula) {
        java.util.regex.Matcher m = VAR_PATTERN.matcher(userFormula);
        while (m.find()) {
            if (insideQuoted(userFormula, m.start())) {
                continue;
            }
            if (m.start() > 0 && isIdentPart(userFormula.charAt(m.start() - 1))) {
                throw new FormulaSyntaxException("变量 " + m.group()
                        + " 与前面的字符直接相连，缺少运算符或空格（变量只能与运算符、空格、括号、逗号相邻）");
            }
            int after = m.end();
            if (after < userFormula.length()) {
                char c = userFormula.charAt(after);
                if (isIdentPart(c) || c == '{') {
                    throw new FormulaSyntaxException("变量 " + m.group()
                            + " 与后面的字符直接相连，缺少运算符或空格（正确示例：" + m.group() + " >= 3）");
                }
            }
        }
    }

    //------------------------------ if → 三元 ------------------------------

    private String rewriteIf(String s) {
        StringBuilder out = new StringBuilder(s.length() + 8);
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '"' || c == '\'') {
                int[] after = copyQuoted(s, i, out);
                i = after[0];
                continue;
            }
            if (c == 'i' && isIfToken(s, i)) {
                int openParen = i + 2;
                while (openParen < n && Character.isWhitespace(s.charAt(openParen))) {
                    openParen++;
                }
                if (openParen < n && s.charAt(openParen) == '(') {
                    int close = matchingParen(s, openParen);
                    List<String> parts = splitTopLevelCommas(s, openParen + 1, close);
                    if (parts.size() == 3) {
                        out.append('(')
                                .append(rewriteIf(parts.get(0).strip())).append(" ? ")
                                .append(rewriteIf(parts.get(1).strip())).append(" : ")
                                .append(rewriteIf(parts.get(2).strip()))
                                .append(')');
                        i = close + 1;
                        continue;
                    }
                    //元数不对：保持原样交给 Aviator 语法报错（中文包装在引擎层）
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /** s[start] 处是否为独立的 if 标识符（前一字符不是标识符字符；后面紧跟的是 "if" 全词） */
    private boolean isIfToken(String s, int start) {
        if (start + 2 > s.length() || !s.startsWith("if", start)) {
            return false;
        }
        if (start + 2 < s.length() && isIdentPart(s.charAt(start + 2))) {
            return false;//elseif / xif
        }
        if (start > 0 && isIdentPart(s.charAt(start - 1))) {
            return false;
        }
        return true;
    }

    private boolean isIdentPart(char c) {
        return c == '_' || Character.isLetterOrDigit(c);
    }

    /** 从开括号位置（必须是 '('）找配对的 ')'，跳过引号与嵌套；不配对抛业务异常 */
    private int matchingParen(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\'') {
                int[] after = skipQuoted(s, i);
                i = after[0] - 1;//for 循环再 +1
                continue;
            }
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        throw new FormulaSyntaxException("公式括号不配对（多了左括号）");
    }

    /** 切 [from,to) 内顶层逗号（深度 0、跳过引号） */
    private List<String> splitTopLevelCommas(String s, int from, int to) {
        List<String> parts = new ArrayList<>(4);
        int depth = 0;
        int segStart = from;
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\'') {
                int[] after = skipQuoted(s, i);
                i = after[0] - 1;
                continue;
            }
            if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
            } else if (c == ',' && depth == 0) {
                parts.add(s.substring(segStart, i));
                segStart = i + 1;
            }
        }
        parts.add(s.substring(segStart, to));
        return parts;
    }

    /** 复制引号字符串到 out（含引号本体，处理转义），返回[结束位置( exclusive )] */
    private int[] copyQuoted(String s, int quoteStart, StringBuilder out) {
        int[] span = skipQuoted(s, quoteStart);
        out.append(s, quoteStart, span[0]);
        return span;
    }

    /** 返回引号串之后的位置(exclusive)；未闭合则到串尾 */
    private int[] skipQuoted(String s, int quoteStart) {
        char quote = s.charAt(quoteStart);
        int i = quoteStart + 1;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                i += 2;
                continue;
            }
            if (c == quote) {
                return new int[]{i + 1};
            }
            i++;
        }
        return new int[]{s.length()};
    }

    //------------------------------ case_range 元数静态校验 ------------------------------

    /**
     * case_range 顶层元数静态计数（探针实证 Aviator compile 不校函数元数，错元数要等运行时才炸）：
     * 形如 {@code case_range(x, v0, t1, v1, …, tn, vn)}，总参数=2+2n（偶数，最小 4）。
     * 字符串字面量内的同名文本跳过；嵌套 case_range 各自独立计数。
     *
     * @throws FormulaSyntaxException 元数为奇数或少于 4
     */
    public void validateCaseRangeArity(String userFormula) {
        java.util.regex.Matcher m = CASE_RANGE_HEAD.matcher(userFormula);
        while (m.find()) {
            //字符串字面量内的命中忽略：命中起点若落在某个引号区间内则跳过
            if (insideQuoted(userFormula, m.start())) {
                continue;
            }
            int open = m.end() - 1;
            int close = matchingParen(userFormula, open);
            List<String> args = splitTopLevelCommas(userFormula, open + 1, close);
            int argc = args.size();
            if (argc < 4 || (argc - 2) % 2 != 0) {
                throw new FormulaSyntaxException("case_range 参数个数非法：须为 case_range(x, 低值, 阈值1, 映射值1, …)"
                        + "（x 之外成对出现，总数为偶数且至少 4 个参数），实际 " + argc + " 个参数");
            }
        }
    }

    /** 位置 pos 是否落在字符串字面量内 */
    private boolean insideQuoted(String s, int pos) {
        for (int i = 0; i < pos && i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\'') {
                int[] after = skipQuoted(s, i);
                if (pos < after[0]) {
                    return true;
                }
                i = after[0] - 1;
            }
        }
        return false;
    }
}
