package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.dto.PerfOptionItem;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.stream.Collectors;

/**
 * 挂接指标 JSON/枚举校验工具（P2-F4a，F4b 扩展档分覆盖/否决）。
 * 保存期与 F6 校验器（E6/E9）同源调用，避免两处口径漂移。
 * <p>
 * F4b 开放字段（2026-10-29，详设 §5.4/§5.5）：MAPJSON 档分覆盖（双向存在校验+档分必填 P2-25+
 * 活选项全覆盖 P2-24）、VETO+VETOJSON 否决（分数操作模型）。
 *
 * @author farm2-perf
 */
public class PerfGitemJsonUtils {

    /** 动态行聚合白名单（裸枚举：P2-23；P3-F0 起另放行 expr JSON 行模板） */
    public static final Set<String> AGGR_FUNCS = Set.of("sum", "avg", "max", "min");
    /** 行模板长度上限（同公式 2048） */
    private static final int ROW_TPL_MAX_LEN = 2048;
    /** 行模板允许的标量函数子集（P3 详设 §4.5 去掉事件/opt_value；
     *  trimmean/median/count_ratio 是集合策略从不进公式；if 为门面名，F1 翻译三元，F0 仅静态识别） */
    public static final Set<String> ROW_EXPR_FUNCS = Set.of(
            "sum", "avg", "max", "min", "count", "if", "case_range");
    /** 行模板变量 {row.valuekey[.attr]}（attr=挂接级三级目标值，仅数字型值） */
    private static final java.util.regex.Pattern ROW_VAR_PATTERN =
            java.util.regex.Pattern.compile("\\{row\\.([a-z][a-z0-9_]*)(?:\\.(targetval|baseval|stretchval))?}");
    /** 行间聚合变量 {rows.valuekey.sum/avg/max/min}（P4：所有动态行原始值的聚合，供归一化权重等场景） */
    private static final java.util.regex.Pattern ROWS_AGG_PATTERN =
            java.util.regex.Pattern.compile("\\{rows\\.([a-z][a-z0-9_]*)\\.(sum|avg|max|min)}");
    /** 回显源同行值·简写 {echo.valuekey}（P4-echo：职次最近源；前排票按行序号对齐同行，跨单元 dynitem ID 不同） */
    private static final java.util.regex.Pattern ECHO_VAR_PATTERN =
            java.util.regex.Pattern.compile("\\{echo\\.([a-z][a-z0-9_]*)}");
    /** 回显源同行值·限定源 {echo.unitkey.valuekey}（多源时指定前排单元） */
    private static final java.util.regex.Pattern ECHO_QVAR_PATTERN =
            java.util.regex.Pattern.compile("\\{echo\\.([a-z][a-z0-9_]*)\\.([a-z][a-z0-9_]*)}");
    /** 回显源行间聚合·简写 {echo.rows.valuekey.sum/avg/max/min}（职次最近源） */
    private static final java.util.regex.Pattern ECHO_ROWS_AGG_PATTERN =
            java.util.regex.Pattern.compile("\\{echo\\.rows\\.([a-z][a-z0-9_]*)\\.(sum|avg|max|min)}");
    /** 回显源行间聚合·限定源 {echo.unitkey.rows.valuekey.sum/avg/max/min} */
    private static final java.util.regex.Pattern ECHO_QROWS_AGG_PATTERN =
            java.util.regex.Pattern.compile(
                    "\\{echo\\.([a-z][a-z0-9_]*)\\.rows\\.([a-z][a-z0-9_]*)\\.(sum|avg|max|min)}");
    /** 行模板花括号块（结构兜底校验用） */
    private static final java.util.regex.Pattern ANY_BRACE_PATTERN =
            java.util.regex.Pattern.compile("\\{([^{}]*)}");
    /** 三级目标值三档键（List 保序：归一输出键序固定 base/target/stretch） */
    private static final List<String> TARGET_KEYS = List.of("base", "target", "stretch");
    /** 档分/否决数值小数位上限（系统默认精度，与权重/分数线同口径） */
    private static final int SCORE_SCALE = 2;
    /** 行为锚点（BARS）纯文本长度上限 */
    private static final int BARS_MAX = 500;
    /** 跨级加减分操作：add=加减分（正加负减、≠0）/ setto=置为固定分（≤作用域组上限）；
     *  作用域=祖先链组 ID（2026-10-29 拍板，原 sheet/group 枚举与 deduct 废弃——v0.0.6 未发布无存量） */
    public static final Set<String> VETO_OPS = Set.of("add", "setto");

    private PerfGitemJsonUtils() {
    }

    /**
     * 动态行+聚合勾稽：dynamicadd 只许 0/1；=1 时 aggrfunc 必填，两种形态：
     * <ul>
     *   <li>裸枚举 sum/avg/max/min（P2-23）；</li>
     *   <li>行模板 JSON（P3-F0，详设 §5.2）：{"fn":"expr","aggr":"sum|avg|max|min","tpl":"…"}，
     *       tpl 变量仅 {row.valuekey[.targetval/.baseval/.stretchval]}，函数走 {@link #ROW_EXPR_FUNCS}；
     *       Aviator 编译校验随 F1、求值随 F2，本刀只做结构静态校验。</li>
     * </ul>
     * dynamicadd=0 时强制返回 null（落库空）。
     */
    public static String checkDynamicAggr(String dynamicadd, String aggrfunc, List<PerfIvalue> values) {
        String dyn = StringUtils.trimToNull(dynamicadd) == null ? "0" : dynamicadd.trim();
        if (!"0".equals(dyn) && !"1".equals(dyn)) {
            throw new RuntimeException("动态加行取值只能为 0 或 1:" + dynamicadd);
        }
        String fn = StringUtils.trimToNull(aggrfunc);
        if ("0".equals(dyn)) {
            return null;//DYNAMICADD=0 强制空
        }
        if (fn == null) {
            throw new RuntimeException("开启动态加行时必须选择行聚合方式（sum/avg/max/min/自定义公式）");
        }
        if (AGGR_FUNCS.contains(fn)) {
            return fn;
        }
        //非裸枚举：按行模板 JSON 校验（旧 "expr:xxx" 前缀形态等非法串在此被拒）
        return checkRowExpr(fn, values);
    }

    /**
     * 行级 expr 模板归一+静态校验（P3-F0；编译/求值分别在 F1/F2）。
     * 归一输出键序固定 fn/aggr/tpl 的 JSON 串。
     */
    public static String checkRowExpr(String rawJson, List<PerfIvalue> values) {
        JSONObject obj;
        try {
            obj = JSON.parseObject(rawJson);
        } catch (Exception e) {
            throw new RuntimeException("行聚合方式非法（sum/avg/max/min 或自定义公式 JSON 对象）:" + rawJson);
        }
        if (obj == null || !"expr".equals(obj.getString("fn"))) {
            throw new RuntimeException("自定义行聚合必须是 {\"fn\":\"expr\",...} 形态");
        }
        String aggr = StringUtils.trimToEmpty(obj.getString("aggr"));
        if (!AGGR_FUNCS.contains(aggr)) {
            throw new RuntimeException("自定义行聚合的外层聚合方式非法（sum/avg/max/min）:" + aggr);
        }
        String tpl = StringUtils.trimToNull(obj.getString("tpl"));
        if (tpl == null) {
            throw new RuntimeException("自定义行聚合公式不能为空（如 {row.评分}*{row.权重}）");
        }
        if (tpl.length() > ROW_TPL_MAX_LEN) {
            throw new RuntimeException("自定义行聚合公式长度不能超过 " + ROW_TPL_MAX_LEN + " 字符");
        }
        checkRowExprStructure(tpl, values == null ? List.of() : values);
        //P3-F1：结构通过后补 Aviator 编译校验（F0 时编译能力未建；行坐标 {row.x} 对编译器只是未绑定变量）
        try {
            org.farm2.perf.engine.PerfEngines.get().compileChecked(tpl);
        } catch (RuntimeException e) {
            throw new RuntimeException("行公式不合法：" + e.getMessage());
        }
        JSONObject out = new JSONObject(new LinkedHashMap<>());
        out.put("fn", "expr");
        out.put("aggr", aggr);
        out.put("tpl", tpl);
        return out.toJSONString();
    }

    /** 行模板中的一个三级目标值引用：本指标值槽 + 三档属性（行方言恒引本指标，无 indkey 维度） */
    public record RowTargetRef(String valuekey, String attr) {
    }

    /**
     * 提取动态行 expr 模板 {@code {row.值key.targetval|baseval|stretchval}} 的全部三级目标值引用。
     * 入参为挂接 AGGRFUNC（expr JSON 串）；非 expr/空/坏 JSON 返回空。只收三档目标值（行方言无 unit），
     * 同坐标去重。供方案校验核对“行公式引用的目标值是否已在 TARGETJSON 配置”，缺配引擎期静默失败。
     */
    public static List<RowTargetRef> extractRowTargetRefs(String aggrfunc) {
        Set<RowTargetRef> refs = new LinkedHashSet<>();
        if (StringUtils.isBlank(aggrfunc)) {
            return List.of();
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(aggrfunc);
        } catch (Exception e) {
            return List.of();
        }
        if (obj == null || !"expr".equals(obj.getString("fn"))) {
            return List.of();
        }
        String tpl = obj.getString("tpl");
        if (StringUtils.isBlank(tpl)) {
            return List.of();
        }
        Matcher m = ROW_VAR_PATTERN.matcher(tpl);
        while (m.find()) {
            //ROW_VAR_PATTERN 属性组已限定 targetval/baseval/stretchval，group(2) 非空即三档之一
            if (m.group(2) != null) {
                refs.add(new RowTargetRef(m.group(1), m.group(2)));
            }
        }
        return new ArrayList<>(refs);
    }

    /** 行模板结构静态校验：括号配对、函数白名单、变量仅 {row.数字值key[.attr]} */
    private static void checkRowExprStructure(String tpl, List<PerfIvalue> values) {
        //小括号配对
        int depth = 0;
        for (int i = 0; i < tpl.length(); i++) {
            char c = tpl.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth < 0) {
                    throw new RuntimeException("行公式括号不配对（多了右括号）:" + tpl);
                }
            }
        }
        if (depth != 0) {
            throw new RuntimeException("行公式括号不配对（多了左括号）:" + tpl);
        }
        //函数白名单（宽形态含大写：大写函数名按未注册拒）
        java.util.regex.Matcher fm = java.util.regex.Pattern.compile("([A-Za-z_][A-Za-z0-9_]*)\\s*\\(").matcher(tpl);
        while (fm.find()) {
            String fnName = fm.group(1);
            if (!ROW_EXPR_FUNCS.contains(fnName)) {
                throw new RuntimeException("行公式含未注册函数「" + fnName + "」（可用："
                        + String.join("/", ROW_EXPR_FUNCS) + "）");
            }
        }
        //花括号配对 + 每个变量块必须是 {row.valuekey[.attr]}
        int brace = 0;
        for (int i = 0; i < tpl.length(); i++) {
            char c = tpl.charAt(i);
            if (c == '{') {
                brace++;
            } else if (c == '}') {
                brace--;
                if (brace < 0) {
                    throw new RuntimeException("行公式花括号不配对（多了右花括号）:" + tpl);
                }
            }
        }
        if (brace != 0) {
            throw new RuntimeException("行公式花括号不配对（少了右花括号）:" + tpl);
        }
        Map<String, PerfIvalue> numByKey = new LinkedHashMap<>();
        for (PerfIvalue v : values) {
            if (PerfValueType.isNumber(v.getValuetype())) {
                numByKey.put(v.getValuekey(), v);
            }
        }
        java.util.regex.Matcher bm = ANY_BRACE_PATTERN.matcher(tpl);
        while (bm.find()) {
            String inner = bm.group(1);
            String token = "{" + inner + "}";
            //行间聚合变量（P4）：{rows.值key.sum/avg/max/min}
            java.util.regex.Matcher rm = ROWS_AGG_PATTERN.matcher(token);
            if (rm.matches()) {
                String valueKey = rm.group(1);
                if (!numByKey.containsKey(valueKey)) {
                    throw new RuntimeException("行间聚合引用了本指标不存在的数字型值「" + valueKey
                            + "」（{rows.值key.sum/avg/max/min} 的值 key 须是本指标数字值）");
                }
                continue;
            }
            //回显源（P4-echo 多源）：四种形态
            // {echo.值key}（简写=职次最近源）/{echo.单元key.值key}（限定源）
            // {echo.rows.值key.聚合}（简写）/{echo.单元key.rows.值key.聚合}（限定源）
            String echoValueKey = matchEchoValueKey(token);
            if (echoValueKey != null) {
                if (!numByKey.containsKey(echoValueKey)) {
                    throw new RuntimeException("回显源引用了本指标不存在的数字型值「" + echoValueKey
                            + "」（echo 变量的值 key 须是本指标数字值；文本等类型仅供只读回显不进公式）");
                }
                continue;
            }
            java.util.regex.Matcher vm = ROW_VAR_PATTERN.matcher(token);
            if (!vm.matches()) {
                throw new RuntimeException("行公式含无法识别的变量 {" + inner
                        + "}（支持 {row.值key}、{row.值key.targetval/baseval/stretchval}、"
                        + "{rows.值key.sum/avg/max/min}、{echo.值key}、{echo.单元key.值key}、"
                        + "{echo.rows.值key.sum/avg/max/min}、{echo.单元key.rows.值key.sum/avg/max/min}）");
            }
            String valueKey = vm.group(1);
            PerfIvalue v = numByKey.get(valueKey);
            if (v == null) {
                throw new RuntimeException("行公式引用了本指标不存在的数字型值「" + valueKey
                        + "」（请用插入按钮选择，或先在指标定义中添加数字值）");
            }
            //attr 仅挂数字型值——能进 numByKey 即数字型，attr（目标/基准/挑战值）天然合法
        }
    }

    /**
     * echo 变量四形态匹配，返回所引用的值 key；非 echo 变量返回 null。
     * 顺序：限定源行间聚合 → 简写行间聚合 → 限定源同行值 → 简写同行值。
     * {@code {echo.rows.x}}（缺聚合函数）按形态错误抛业务异常。
     */
    private static String matchEchoValueKey(String token) {
        java.util.regex.Matcher qra = ECHO_QROWS_AGG_PATTERN.matcher(token);
        if (qra.matches()) {
            return qra.group(2);
        }
        java.util.regex.Matcher ra = ECHO_ROWS_AGG_PATTERN.matcher(token);
        if (ra.matches()) {
            return ra.group(1);
        }
        java.util.regex.Matcher qv = ECHO_QVAR_PATTERN.matcher(token);
        if (qv.matches()) {
            if ("rows".equals(qv.group(1))) {
                throw new RuntimeException("回显行间聚合形态应为 {echo.rows.值key.sum/avg/max/min}（缺聚合函数）:"
                        + token);
            }
            return qv.group(2);
        }
        java.util.regex.Matcher ev = ECHO_VAR_PATTERN.matcher(token);
        return ev.matches() ? ev.group(1) : null;
    }

    /** echo 引用（单元保存期交叉校验用）：unitKey=null=简写（职次最近源） */
    public record EchoRef(String unitKey, String valueKey) {
    }

    /**
     * 提取行模板中的全部 echo 引用（单元保存期校验：值须在回显字段内、限定源须在回显名单内）。
     * 只做形态提取（值是否数字型已在挂接保存期校验）；非 echo 花括号不返回。
     */
    public static List<EchoRef> extractEchoRefs(String tpl) {
        List<EchoRef> refs = new ArrayList<>();
        if (tpl == null || tpl.isBlank() || !tpl.contains("{echo.")) {
            return refs;
        }
        java.util.regex.Matcher bm = ANY_BRACE_PATTERN.matcher(tpl);
        while (bm.find()) {
            String token = "{" + bm.group(1) + "}";
            java.util.regex.Matcher qra = ECHO_QROWS_AGG_PATTERN.matcher(token);
            if (qra.matches()) {
                refs.add(new EchoRef(qra.group(1), qra.group(2)));
                continue;
            }
            java.util.regex.Matcher ra = ECHO_ROWS_AGG_PATTERN.matcher(token);
            if (ra.matches()) {
                refs.add(new EchoRef(null, ra.group(1)));
                continue;
            }
            java.util.regex.Matcher qv = ECHO_QVAR_PATTERN.matcher(token);
            if (qv.matches() && !"rows".equals(qv.group(1))) {
                refs.add(new EchoRef(qv.group(1), qv.group(2)));
                continue;
            }
            java.util.regex.Matcher ev = ECHO_VAR_PATTERN.matcher(token);
            if (ev.matches()) {
                refs.add(new EchoRef(null, ev.group(1)));
            }
        }
        return refs;
    }

    /** 动态加行开关归一（0/1，空=0） */
    public static String normalizeDynamicadd(String dynamicadd) {
        String dyn = StringUtils.trimToNull(dynamicadd);
        return dyn == null ? "0" : dyn;
    }

    /**
     * 三级目标值归一+校验（§5.3）：{valuekey:{base,target,stretch}}，键必须是该指标现存数字型值
     * （失效键拒绝保存，E6 同口径；非数字值不出键）；三档可空、小数位≤该值 SCALE；全空归一 null。
     *
     * @param raw    原始 JSON（空串/null 返回 null）
     * @param values 指标当前值定义（鲜活比对：调用方须取指标最新 values）
     */
    public static String normalizeTargetjson(String raw, List<PerfIvalue> values) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(raw);
        } catch (Exception e) {
            throw new RuntimeException("三级目标值不是合法 JSON 对象");
        }
        if (obj == null || obj.isEmpty()) {
            return null;
        }
        Map<String, PerfIvalue> numValues = values.stream()
                .filter(v -> PerfValueType.isNumber(v.getValuetype()))
                .collect(Collectors.toMap(PerfIvalue::getValuekey, v -> v, (a, b) -> a,
                        LinkedHashMap::new));
        Set<String> allKeys = values.stream().map(PerfIvalue::getValuekey).collect(Collectors.toSet());
        JSONObject out = new JSONObject(new LinkedHashMap<>());
        for (String vkey : obj.keySet()) {
            if (!allKeys.contains(vkey)) {
                throw new RuntimeException("三级目标值包含已不存在的指标值「" + vkey
                        + "」，请先在配置窗消解失效行（删除该行）后再保存");
            }
            if (!numValues.containsKey(vkey)) {
                throw new RuntimeException("三级目标值只能配置数字型值，「" + vkey + "」不是数字值");
            }
            //先判类型再取：标量（如 {"value":5}）盲转会抛 ClassCastException 泄露内部类名
            Object rawEntry = obj.get(vkey);
            if (!(rawEntry instanceof Map)) {
                throw new RuntimeException("三级目标值「" + vkey + "」格式不合法（应为 {base,target,stretch}）");
            }
            JSONObject entry = obj.getJSONObject(vkey);
            int scale = numValues.get(vkey).getScale() == null ? 2 : numValues.get(vkey).getScale();
            JSONObject normEntry = new JSONObject(new LinkedHashMap<>());
            for (String tkey : TARGET_KEYS) {
                Object val = entry.get(tkey);
                if (val == null) {
                    continue;
                }
                BigDecimal num;
                try {
                    num = new BigDecimal(val.toString());
                } catch (NumberFormatException e) {
                    throw new RuntimeException("三级目标值「" + vkey + "." + tkey + "」不是数字:" + val);
                }
                if (num.stripTrailingZeros().scale() > scale) {
                    throw new RuntimeException("三级目标值「" + vkey + "." + tkey
                            + "」小数位不能超过该值精度 " + scale + " 位");
                }
                //stripTrailingZeros 后用 toPlainString 重建：避免整数被序列化成科学计数法（60→6E+1）
                normEntry.put(tkey, new BigDecimal(num.stripTrailingZeros().toPlainString()));
            }
            if (!normEntry.isEmpty()) {
                out.put(vkey, normEntry);
            }
        }
        return out.isEmpty() ? null : out.toJSONString();
    }

    /** 0/1 开关归一（空=0） */
    public static String normalizeSwitch(String val, String label) {
        String v = StringUtils.trimToNull(val) == null ? "0" : val.trim();
        if (!"0".equals(v) && !"1".equals(v)) {
            throw new RuntimeException(label + "取值只能为 0 或 1:" + val);
        }
        return v;
    }

    /**
     * 选项档分覆盖归一+校验（§5.4，P2-24/25）：
     * {valuekey:{opt_value:{score,bars}}}，从指标 OPTIONS 拷贝加载后独立可覆盖。
     * <ul>
     * <li>键=该指标现存选项型值（失效键拒绝保存，红行人工消解，E6 同口径）；</li>
     * <li>档键=该值现存选项（失效档拒绝）；<b>反向全覆盖</b>：每个选项型值的活选项必须全部落键
     * （P2-24②：新选项经配置窗自动补行，保存全量落键）；</li>
     * <li>score 一律必填（P2-25 一刀切，不分指标有无公式/单元聚合方式）、≤2 位小数、允许负数（扣分制）；</li>
     * <li>bars 纯文本 ≤500 可空（空不落键）。</li>
     * </ul>
     * 调用方口径：MAPJSON 恒空（null/空串）的行不在本方法校验（批量挂接默认行兼容），F6 E6 兜底扫描。
     *
     * @param raw    原始 JSON（空串/null 返回 null=未配置）
     * @param values 指标当前值定义（鲜活比对：调用方须取指标最新 values）
     */
    public static String normalizeMapjson(String raw, List<PerfIvalue> values) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(raw);
        } catch (Exception e) {
            throw new RuntimeException("档分覆盖不是合法 JSON 对象");
        }
        if (obj == null || obj.isEmpty()) {
            return null;
        }
        Map<String, Set<String>> optionValues = new LinkedHashMap<>();
        Map<String, Map<String, String>> optionLabels = new LinkedHashMap<>();
        for (PerfIvalue v : values) {
            if (!PerfValueType.isOption(v.getValuetype())) {
                continue;
            }
            Set<String> opts = new LinkedHashSet<>();
            Map<String, String> labels = new LinkedHashMap<>();
            for (PerfOptionItem item : safeParseOptions(v.getOptions())) {
                if (item == null || item.getValue() == null) {
                    continue;
                }
                opts.add(item.getValue());
                labels.put(item.getValue(),
                        item.getLabel() == null ? item.getValue() : item.getLabel());
            }
            optionValues.put(v.getValuekey(), opts);
            optionLabels.put(v.getValuekey(), labels);
        }
        Set<String> allKeys = values.stream().map(PerfIvalue::getValuekey).collect(Collectors.toSet());
        JSONObject out = new JSONObject(new LinkedHashMap<>());
        for (String vkey : obj.keySet()) {
            if (!allKeys.contains(vkey)) {
                throw new RuntimeException("档分覆盖包含已不存在的指标值「" + vkey
                        + "」，请先在配置窗消解失效行（删除该行）后再保存");
            }
            if (!optionValues.containsKey(vkey)) {
                throw new RuntimeException("档分覆盖只能配置选项型值，「" + vkey + "」不是选项单选值");
            }
            Object rawEntry = obj.get(vkey);
            if (!(rawEntry instanceof Map)) {
                throw new RuntimeException("档分覆盖「" + vkey + "」格式不合法（应为 {选项值:{score,bars}}）");
            }
            JSONObject entry = obj.getJSONObject(vkey);
            Map<String, String> labels = optionLabels.get(vkey);
            JSONObject normEntry = new JSONObject(new LinkedHashMap<>());
            for (String opt : entry.keySet()) {
                if (!optionValues.get(vkey).contains(opt)) {
                    throw new RuntimeException("档分覆盖包含已不存在的选项「" + labels.getOrDefault(opt, opt)
                            + "」，请先在配置窗消解失效行（删除该行）后再保存");
                }
                Object rawOpt = entry.get(opt);
                if (!(rawOpt instanceof Map)) {
                    throw new RuntimeException("档分覆盖「" + labels.getOrDefault(opt, opt)
                            + "」格式不合法（应为 {score,bars}）");
                }
                JSONObject optObj = entry.getJSONObject(opt);
                Object scoreRaw = optObj.get("score");
                if (scoreRaw == null || StringUtils.isBlank(scoreRaw.toString())) {
                    throw new RuntimeException("选项「" + labels.getOrDefault(opt, opt) + "」未配档分（档分一律必填，允许负数）");
                }
                BigDecimal score;
                try {
                    score = new BigDecimal(scoreRaw.toString());
                } catch (NumberFormatException e) {
                    throw new RuntimeException("选项「" + labels.getOrDefault(opt, opt) + "」档分不是数字:" + scoreRaw);
                }
                if (score.stripTrailingZeros().scale() > SCORE_SCALE) {
                    throw new RuntimeException("选项「" + labels.getOrDefault(opt, opt)
                            + "」档分小数位不能超过 " + SCORE_SCALE + " 位");
                }
                JSONObject normOpt = new JSONObject(new LinkedHashMap<>());
                normOpt.put("score", new BigDecimal(score.stripTrailingZeros().toPlainString()));
                String bars = StringUtils.trimToNull(optObj.getString("bars"));
                if (bars != null) {
                    if (bars.length() > BARS_MAX) {
                        throw new RuntimeException("选项「" + labels.getOrDefault(opt, opt)
                                + "」行为锚点不能超过 " + BARS_MAX + " 字");
                    }
                    normOpt.put("bars", bars);
                }
                normEntry.put(opt, normOpt);
            }
            if (!normEntry.isEmpty()) {
                out.put(vkey, normEntry);
            }
        }
        //反向全覆盖（P2-24②）：每个选项型值的活选项必须全部落键（防止配置窗漏带新选项保存）
        for (Map.Entry<String, Set<String>> e : optionValues.entrySet()) {
            JSONObject entry = out.getJSONObject(e.getKey());
            for (String opt : e.getValue()) {
                if (entry == null || !entry.containsKey(opt)) {
                    throw new RuntimeException("选项型值「" + e.getKey() + "」的选项「"
                            + optionLabels.get(e.getKey()).getOrDefault(opt, opt)
                            + "（" + opt + "）」缺少档分配置（活选项必须全覆盖）");
                }
            }
        }
        return out.isEmpty() ? null : out.toJSONString();
    }

    /**
     * 跨级加减分规则归一+校验（2026-10-29 真机拍板由"否决权"泛化；E9 同口径）：
     * {"trigger":{"type":"option|number",...},"action":{"scope":组ID,"op":"add|setto","value":N},"review":bool}
     * <ul>
     * <li>trigger type=option：valueKey=现存选项型值、optValue=该值现存选项（失效拒绝）；</li>
     * <li>trigger type=number：valueKey=现存数字型值、min/max 可空=不限（至少一端、min≤max）——
     * 录入值落入 [min,max] 即触发（闭区间）；</li>
     * <li>action.scope=作用域组 ID，必须是挂接所在组→根组祖先链上的组（跨级：本组/中间聚合组/总分）；</li>
     * <li>op=add 加减分（值可正可负、≠0）；op=setto 置为固定分（≥0≤作用域组 MAXSCORE，空=不限）；数值 ≤2 位；</li>
     * <li>review=true 时 action 可空（纯打标转人工审议）。</li>
     * </ul>
     * 分值公式（按本期值加权/公式计算）随 F5 公式编辑器开放，本批不收（占位 UI 注记）。
     *
     * @param veto       开关 0/1（=0 强制返回 null）
     * @param vetojson   规则 JSON（=1 时必填）
     * @param scopeChain 作用域链：挂接所在组→…→根组（首元素=本组；上溯构造见 Service）
     */
    public static String checkVeto(String veto, String vetojson, List<PerfIvalue> values,
                                   List<PerfGroup> scopeChain) {
        String on = normalizeSwitch(veto, "加减分规则开关");
        if (!"1".equals(on)) {
            return null;
        }
        if (StringUtils.isBlank(vetojson)) {
            throw new RuntimeException("开启加减分规则时必须配置规则（触发条件与操作）");
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(vetojson);
        } catch (Exception e) {
            throw new RuntimeException("加减分规则不是合法 JSON 对象");
        }
        if (obj == null || obj.isEmpty()) {
            throw new RuntimeException("开启加减分规则时必须配置规则（触发条件与操作）");
        }
        Map<String, PerfGroup> scopes = new LinkedHashMap<>();
        for (PerfGroup g : scopeChain == null ? List.<PerfGroup>of() : scopeChain) {
            if (g != null && g.getId() != null) {
                scopes.put(g.getId(), g);
            }
        }
        if (scopes.isEmpty()) {
            throw new RuntimeException("加减分规则作用域链为空（数据异常），请联系管理员");
        }
        //trigger：标量值先判类型防 fastjson 盲转泄内部异常
        Object rawTrigger = obj.get("trigger");
        if (!(rawTrigger instanceof Map)) {
            throw new RuntimeException("加减分触发条件非法（type 只支持 option/number）");
        }
        JSONObject trigger = obj.getJSONObject("trigger");
        String trigType = StringUtils.trimToEmpty(trigger.getString("type"));
        String valueKey = StringUtils.trimToEmpty(trigger.getString("valueKey"));
        PerfIvalue trigValue = values.stream()
                .filter(v -> valueKey.equals(v.getValuekey())).findFirst().orElse(null);
        if (trigValue == null) {
            throw new RuntimeException("加减分触发值不存在（指标值定义可能已变更）:" + valueKey);
        }
        JSONObject normTrigger = new JSONObject(new LinkedHashMap<>());
        normTrigger.put("type", trigType);
        normTrigger.put("valueKey", valueKey);
        if ("option".equals(trigType)) {
            if (!PerfValueType.isOption(trigValue.getValuetype())) {
                throw new RuntimeException("选项触发只能挂在选项型值上:" + valueKey);
            }
            String optValue = StringUtils.trimToEmpty(trigger.getString("optValue"));
            boolean optLive = false;
            String optLabel = optValue;
            for (PerfOptionItem item : safeParseOptions(trigValue.getOptions())) {
                if (item != null && optValue.equals(item.getValue())) {
                    optLive = true;
                    optLabel = item.getLabel() == null ? optValue : item.getLabel();
                    break;
                }
            }
            if (!optLive) {
                throw new RuntimeException("加减分触发选项「" + optLabel + "」已不存在（指标选项定义可能已变更）");
            }
            normTrigger.put("optValue", optValue);
        } else if ("number".equals(trigType)) {
            if (!PerfValueType.isNumber(trigValue.getValuetype())) {
                throw new RuntimeException("数值触发只能挂在数字型值上:" + valueKey);
            }
            BigDecimal min = parseBound(trigger.get("min"), "触发范围下限");
            BigDecimal max = parseBound(trigger.get("max"), "触发范围上限");
            if (min == null && max == null) {
                throw new RuntimeException("数值触发范围至少要设一端（下限/上限，空=不限）");
            }
            if (min != null && max != null && min.compareTo(max) > 0) {
                throw new RuntimeException("数值触发范围下限不能大于上限:" + min + "~" + max);
            }
            if (min != null) {
                normTrigger.put("min", min);
            }
            if (max != null) {
                normTrigger.put("max", max);
            }
        } else {
            throw new RuntimeException("加减分触发条件非法（type 只支持 option/number）:" + trigType);
        }
        //review 只认真实布尔（标量/损坏值按 false，不泄 fastjson 内部异常，审查 L1）
        boolean review = Boolean.TRUE.equals(obj.get("review"));
        //action：review=true 可空（纯打标）；false 必填；标量值先判类型同 trigger
        Object rawAction = obj.get("action");
        JSONObject action = rawAction instanceof Map ? obj.getJSONObject("action") : null;
        JSONObject normAction = null;
        if (action == null || action.isEmpty()) {
            if (!review) {
                throw new RuntimeException("加减分规则必须配置操作（加减分/置为固定分），或选「仅打标」");
            }
        } else {
            String scope = StringUtils.trimToEmpty(action.getString("scope"));
            PerfGroup scopeGroup = scopes.get(scope);
            if (scopeGroup == null) {
                throw new RuntimeException("加减分作用域非法（只能选本组到总分之间的分组）:" + scope);
            }
            String op = StringUtils.trimToEmpty(action.getString("op"));
            if (!VETO_OPS.contains(op)) {
                throw new RuntimeException("加减分操作非法（add=加减分/setto=置为固定分）:" + op);
            }
            Object valRaw = action.get("value");
            if (valRaw == null || StringUtils.isBlank(valRaw.toString())) {
                throw new RuntimeException("加减分操作数值必填");
            }
            BigDecimal val;
            try {
                val = new BigDecimal(valRaw.toString());
            } catch (NumberFormatException e) {
                throw new RuntimeException("加减分操作数值不是数字:" + valRaw);
            }
            if (val.stripTrailingZeros().scale() > SCORE_SCALE) {
                throw new RuntimeException("加减分操作数值小数位不能超过 " + SCORE_SCALE + " 位");
            }
            val = new BigDecimal(val.stripTrailingZeros().toPlainString());
            if ("add".equals(op) && val.compareTo(BigDecimal.ZERO) == 0) {
                throw new RuntimeException("加减分值不能为 0（正数=加分，负数=扣分）");
            }
            if ("setto".equals(op)) {
                if (val.compareTo(BigDecimal.ZERO) < 0) {
                    throw new RuntimeException("置为固定分值不能为负数");
                }
                BigDecimal maxScore = scopeGroup.getMaxscore();
                if (maxScore != null && val.compareTo(maxScore) > 0) {
                    throw new RuntimeException("置为固定分值不能超过作用域「"
                            + StringUtils.defaultIfBlank(scopeGroup.getName(), scope)
                            + "」上限 " + maxScore + " 分");
                }
            }
            normAction = new JSONObject(new LinkedHashMap<>());
            normAction.put("scope", scope);
            normAction.put("op", op);
            normAction.put("value", val);
        }
        //归一输出键序固定 trigger/action/review（action 白名单三键重建；缺省时保持缺省）
        JSONObject out = new JSONObject(new LinkedHashMap<>());
        out.put("trigger", normTrigger);
        if (normAction != null) {
            out.put("action", normAction);
        }
        out.put("review", review);
        return out.toJSONString();
    }

    /** 触发范围边界解析：null/空=null（不限）；非数字拒绝 */
    private static BigDecimal parseBound(Object raw, String label) {
        if (raw == null || StringUtils.isBlank(raw.toString())) {
            return null;
        }
        try {
            return new BigDecimal(raw.toString());
        } catch (NumberFormatException e) {
            throw new RuntimeException(label + "不是数字:" + raw);
        }
    }

    /** OPTIONS 串安全解析（损坏串按空清单——指标层保存期已校验过 JSON，损坏仅理论态；F6 兜底） */
    private static List<PerfOptionItem> safeParseOptions(String options) {
        if (StringUtils.isBlank(options)) {
            return List.of();
        }
        try {
            return JSON.parseArray(options, PerfOptionItem.class);
        } catch (Exception e) {
            return List.of();
        }
    }
}
