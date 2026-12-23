package org.farm2.perf.engine.expr;

import org.farm2.perf.engine.PerfEnvBuilder;

import java.math.BigDecimal;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 公式实例化（R47）：把用户公式里的花括号坐标按本次求值环境（env）替换为实际取值，
 * 产出可人工核对的实例化串，如 {@code {grp.g005.total}*0.8} → {@code 94.95*0.8}。
 *
 * <ul>
 *   <li>引号字符串内的花括号原样保留（不做替换）；</li>
 *   <li>坐标在环境中缺失或值为 null（未出分/未填）→ {@link #MISSING} 标记；</li>
 *   <li>纯函数、零 Spring、线程安全；不执行公式，只做文本绑定。</li>
 * </ul>
 *
 * @author farm2-perf
 */
public final class PerfFormulaTracer {

    /** 缺失坐标的实例化标记（前端橙色显影） */
    public static final String MISSING = "〈未出分〉";

    private static final Pattern COORD = Pattern.compile("[a-z][a-z0-9_.]*");

    private PerfFormulaTracer() {
    }

    /**
     * @param userFormula 用户原文公式（含花括号坐标）
     * @param env         本次求值环境（PerfEnvBuilder 五套 env 之一，叶值 BigDecimal/嵌套 Map）
     * @return 实例化公式文本
     */
    public static String bind(String userFormula, Map<String, Object> env) {
        if (userFormula == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(userFormula.length() + 16);
        int n = userFormula.length();
        int i = 0;
        while (i < n) {
            char c = userFormula.charAt(i);
            if (c == '"' || c == '\'') {
                int next = skipQuoted(userFormula, i, out);
                i = next;
                continue;
            }
            if (c == '{') {
                int close = userFormula.indexOf('}', i + 1);
                String inner = close > 0 ? userFormula.substring(i + 1, close) : "";
                if (close > 0 && COORD.matcher(inner).matches()) {
                    out.append(lookup(inner, env));
                    i = close + 1;
                    continue;
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /**
     * 沿点分路径取原始值（与 {@link #bind} 同源，供留痕成员装配复用，保证成员取值与实例化串一致）；
     * 任一段缺失/非 Map/值为 null 返回 null（调用方据此标 missing）。
     *
     * <p>值属性坐标（{@code ...INDKEY.VK.ATTR}、{@code row.VK.ATTR}）在 env 中以 {@code VK.ATTR}
     * 扁平键存放（PerfEnvBuilder.withAttrs/row），与翻译器 rewriteCoord 的方括号访问同源：
     * 每到一层 Map 先尝试剩余路径拼成的扁平键，命中即取值，否则继续逐段下钻。
     * 普通嵌套 Map 不含带点键，不会误命中。
     */
    public static Object lookupRaw(String path, Map<String, Object> env) {
        String[] segs = path.split("\\.");
        Object cur = env;
        for (int i = 0; i < segs.length; i++) {
            if (!(cur instanceof Map<?, ?> map)) {
                return null;
            }
            if (i < segs.length - 1) {
                String flatKey = String.join(".", java.util.Arrays.copyOfRange(segs, i, segs.length));
                if (map.containsKey(flatKey)) {
                    return map.get(flatKey);
                }
            }
            if (!map.containsKey(segs[i])) {
                return null;
            }
            cur = map.get(segs[i]);
            if (cur == null) {
                return null;
            }
        }
        return cur;
    }

    /** 沿点分路径走嵌套 Map；缺失即〈未出分〉，否则格式化 */
    private static String lookup(String path, Map<String, Object> env) {
        Object v = lookupRaw(path, env);
        return v == null ? MISSING : format(v);
    }

    /** BigDecimal 显纯数字文本；null=〈未出分〉；非数字（理论不出现）兜底 toString */
    private static String format(Object v) {
        if (v == null) {
            return MISSING;
        }
        BigDecimal bd = PerfEnvBuilder.toDecimal(v);
        return bd == null ? String.valueOf(v) : bd.toPlainString();
    }

    /** 复制引号串（含引号本体，处理转义），返回引号后位置 */
    private static int skipQuoted(String s, int quoteStart, StringBuilder out) {
        char quote = s.charAt(quoteStart);
        int i = quoteStart + 1;
        out.append(quote);
        while (i < s.length()) {
            char c = s.charAt(i);
            out.append(c);
            if (c == '\\' && i + 1 < s.length()) {
                out.append(s.charAt(i + 1));
                i += 2;
                continue;
            }
            i++;
            if (c == quote) {
                return i;
            }
        }
        return i;
    }
}
