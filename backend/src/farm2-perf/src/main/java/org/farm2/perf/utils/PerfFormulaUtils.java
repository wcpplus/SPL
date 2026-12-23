package org.farm2.perf.utils;

import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfIvalue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 组级 FORMULA 静态校验（F5，详设 §3.2-B/E5；P2 只做静态校验，求值归 P3）。
 * <p>
 * 允许的变量形式穷举（R27 全小写，单花括号，长度 ≤2048）：
 * <ul>
 *   <li>CHILDAGGR 公式（第③步 单元/子组/引用→组，scope=CHILD）：
 *       {grp.子组grpkey.total|maxscore|initscore}（聚合/根组，子组限<b>直接孩子</b>）或
 *       {grp.单元unitkey.total}（评价组，直接下级=评分单元，取单元分）；禁引本组；</li>
 *   <li>ITEMAGG 公式（第①步 指标→票「指标汇总到评价人」，scope=ITEM）：
 *       {ind.指标indkey}＝该挂接指标项在<b>本票（当前评价人）内</b>的得分
 *       （指标级 SCOREFORMULA/档分归约产出，§3.2-A）；indkey 限本组挂接。
 *       R45 增 {weight.指标indkey}＝该挂接的指标权重（百分制，未配=0），同限本组挂接、仅 ITEM 场景。
 *       F7-S2 增 {val.指标indkey.值valuekey}＝该挂接指标在本票/共填表的塌缩原始值（数字=录入/动态行
 *       塌缩值，单选=选项档分），仅 ITEM 场景、限本组挂接的值型 3/11（文本/日期/附件静态硬拦），
 *       佐证值可引用；缺值槽不放运行环境，引用缺失按缺数语义整票 pending（N20，不拿 0 顶替）。
 *       <b>不跨评价人</b>——单元维度坐标（grp.*）在票级不出现（2026-10-29 澄清：
 *       原 {grp.单元.total}/{grp.单元.指标.值[.attr]} 两形态废止，裸值引用只属指标级字面坐标轴）；</li>
 *   <li>CHILD 内置量 R45 起为四叶：{grp.子组key.total|maxscore|initscore|weight}，
 *       评价组单元坐标支持 .total/.weight；weight＝配置权重（百分制，公式内自行 /100）。</li>
 *   <li>{param.key}：须在项目参数声明集内；{sheet.coef}：免声明固定叶（两场景均可）。</li>
 * </ul>
 * 纯收集拦截（R44）：CHILD 公式引用结构上永不出分的直接子组（Ctx.nonScorableChildNames，
 * 由装配方按引擎 hasScorableItem 同口径计算）即硬拒，避免保存成功却运行期整条无分。
 * 函数名白名单同 R27 注册表（P3 同源常量化）；括号配对粗校；数字/运算符不校验。
 *
 * @author farm2-perf
 */
public final class PerfFormulaUtils {

    /** 公式场景：CHILD=下级汇总（第③步，引直接子组/本组单元合计）；ITEM=票内汇总（第①步 指标→票，引本组挂接指标项本票得分） */
    public enum Scope { CHILD, ITEM }

    /** 公式长度上限（FORMULA varchar(2048)） */
    public static final int MAX_LEN = 2048;
    /** 内置量（直接子组可取的四叶；R45 增 weight=子组/单元/引用行权重，百分制） */
    private static final Set<String> GROUP_BUILTINS = Set.of("total", "maxscore", "initscore", "weight");
    /**
     * 组公式函数白名单（R27 蛇形小写；P3-F1 收紧）：标量函数 7 个。
     * trimmean/median/count_ratio 是 UNITAGGR 集合策略（进不了公式文本），F1 移出；
     * has_event/event_count 等条件函数随 F4 等次引擎按作用域加入。
     * 注意：Aviator compile 不校函数存在性/元数（探针实证），本白名单正则是未注册函数的唯一拦截闸，
     * 不可被编译校验取代。
     */
    private static final Set<String> FUNCTIONS = Set.of(
            "sum", "avg", "max", "min", "count", "if", "case_range");

    /** 变量提取：{小写开头、小写数字下划线与点组成} */
    private static final Pattern VAR_PATTERN = Pattern.compile("\\{([a-z][a-z0-9_.]*)}");
    /** 函数名提取：标识符后紧跟 ( */
    private static final Pattern FN_PATTERN = Pattern.compile("([a-z_][a-z0-9_]*)\\s*\\(");

    /**
     * 指标级 SCOREFORMULA（§3.2-A 五段式）本指标值引用形态：
     * {grp.unit.item.INDKEY.VALUEKEY[.attr]}（grp/unit/item 为字面坐标轴）。
     * 与 P1 PerfIndicatorServiceImpl 保存期校验同 Pattern（F6 兜底重扫同源，禁止漂移）。
     */
    public static final Pattern SCOREFORMULA_ITEM_REF =
            Pattern.compile("\\{grp\\.unit\\.item\\.([^{}]+?)}");

    /**
     * 指标级 SCOREFORMULA 兜底校验（F6 校验器 E5；P1 保存期已拦，此处只读重扫不抛异常）。
     * 口径同 PerfIndicatorServiceImpl.validateScoreSemantics（R23 得分四态）：
     * 空公式＋≥2 计分值必拒；非空公式＋0 计分值必拒；本指标（第四段=本 INDKEY）的值 key
     * 必须存在，裸值仅允许数字/选项单选，第六段属性限 targetval/baseval/stretchval/unit 且仅数字值；
     * 跨指标引用的存在性由组内校验负责，已知类型可由 checkCrossScoreValueTypes 补查。
     *
     * @return null=通过；非空=错误消息（供校验器记 E5）
     */
    public static String checkIndicatorFormula(String rawFormula, String indkey, List<PerfIvalue> values) {
        long scorable = values.stream()
                .filter(v -> PerfValueType.SCORABLE.contains(v.getValuetype())
                        && !"1".equals(v.getIsassist()))
                .count();
        String formula = StringUtils.trimToNull(rawFormula);
        if (formula == null) {
            if (scorable >= 2) {
                return "指标配置了多个数字/选项型值，必须配置得分公式";
            }
            return null;
        }
        if (scorable == 0) {
            return "仅文本/日期/附件型值（或仅佐证值）的指标为不计分指标，不能配置得分公式";
        }
        String bareNamespaceError = checkBareGrpNamespace(formula);
        if (bareNamespaceError != null) {
            return bareNamespaceError;
        }
        java.util.Map<String, PerfIvalue> byKey = new java.util.HashMap<>();
        for (PerfIvalue v : values) {
            byKey.put(v.getValuekey(), v);
        }
        Matcher m = SCOREFORMULA_ITEM_REF.matcher(formula);
        while (m.find()) {
            String[] segs = m.group(1).split("\\.");
            if (segs.length < 2 || segs.length > 3) {
                return "公式参数须为五段式 {grp.unit.item.指标key.值key}（可再挂.targetval等属性）: " + m.group(0);
            }
            //跨指标引用（第四段≠本指标）的存在性 P3 引擎期校验
            if (!segs[0].equalsIgnoreCase(indkey)) {
                continue;
            }
            PerfIvalue v = byKey.get(segs[1].toLowerCase());
            if (v == null) {
                return "公式引用了当前指标不存在的值:" + segs[1] + "（请用插入函数/参数选择）";
            }
            String attr = segs.length == 3 ? segs[2] : null;
            String valueRefError = checkScoreValueRef(v, attr);
            if (valueRefError != null) {
                return valueRefError;
            }
        }
        //L6 善后：函数白名单闸（Aviator compile 不校未注册函数，拼错函数名只会运行期被吞成 null）。
        //指标得分公式允许集=组公式标量集；事件函数（has_event/event_count）仅分档树/组公式可用、
        //opt_value 仅分档树条件、trimmean/median/count_ratio 是单元聚合策略，均不得出现在此。
        Matcher fnm = FN_PATTERN.matcher(formula);
        while (fnm.find()) {
            String fn = fnm.group(1);
            if (!FUNCTIONS.contains(fn)) {
                return "公式包含不支持的函数「" + fn + "」：指标得分公式仅可使用 "
                        + String.join("、", FUNCTIONS) + "（事件判定请在分档树条件中配置）";
            }
        }
        //P3-F1：翻译+编译层（坏算术/方括号/case_range 元数在保存期拦下；
        //跨指标坐标在编译期只是未绑定变量，不报错——存在性/查环由 F2 校验器 DAG 扫描负责）
        try {
            org.farm2.perf.engine.PerfEngines.get().compileChecked(formula);
        } catch (RuntimeException e) {
            return e.getMessage();
        }
        return null;
    }

    /**
     * 得分公式中的单个值槽引用是否可参与计算。
     *
     * <p>裸值只允许数字（3）/选项单选（11，引擎投影为档分）；文本、长文本、日期、附件
     * 只录入留痕，{@code RowFolder} 不会把它们放进公式环境，必须在配置期硬拦。
     * 带第六段属性时仍沿用原规则：属性名合法且只能挂数字型值。</p>
     *
     * @param attr 第六段属性；null=裸值引用
     * @return null=合法；非空=中文错误消息
     */
    public static String checkScoreValueRef(PerfIvalue v, String attr) {
        if ("1".equals(v.getIsassist())) {
            String name = StringUtils.defaultIfBlank(v.getName(), v.getValuekey());
            return "「" + name + "」已标记为佐证值（仅留痕、不参与得分），不能被得分公式引用:"
                    + v.getValuekey();
        }
        if (attr != null) {
            if (!PerfValueType.NUMBER_VALUE_ATTRS.contains(attr)) {
                return "公式参数属性只能是 targetval/baseval/stretchval/unit:" + attr;
            }
            if (!PerfValueType.isNumber(v.getValuetype())) {
                return "目标值/单位属性只能挂数字型值:" + v.getValuekey();
            }
            return null;
        }
        if (!PerfValueType.SCORABLE.contains(v.getValuetype())) {
            String name = StringUtils.defaultIfBlank(v.getName(), v.getValuekey());
            return "值槽「" + name + "」为非数值型，不能参与得分公式；"
                    + "仅数字/选项单选型值可被直接引用（文本/长文本/日期/附件仅留痕）:"
                    + v.getValuekey();
        }
        return null;
    }

    /**
     * 得分公式只允许通过 {@code {grp.unit.item...}} 坐标取指标值。
     *
     * <p>Aviator 也会接受花括号外的 {@code grp.unit.item.ia.note} 或
     * {@code grp['unit']['item']...} 属性链，但这些写法绕过值槽存在性/类型扫描，
     * 且属性坐标的运行期形态与翻译器产物并不一致。这里在编译前统一拒绝；
     * 引号字符串内的 "grp" 是普通文本，花括号内的合法坐标整段跳过。</p>
     */
    public static String checkBareGrpNamespace(String formula) {
        if (StringUtils.isBlank(formula)) {
            return null;
        }
        char quote = 0;
        for (int i = 0; i < formula.length(); i++) {
            char c = formula.charAt(i);
            if (quote != 0) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '\'' || c == '"') {
                quote = c;
                continue;
            }
            if (c == '{') {
                int close = formula.indexOf('}', i + 1);
                if (close > i) {
                    i = close;
                }
                continue;
            }
            if ((c == 'g' || c == 'G') && i + 3 <= formula.length()
                    && formula.regionMatches(true, i, "grp", 0, 3)
                    && (i == 0 || !isFormulaIdentPart(formula.charAt(i - 1)))
                    && (i + 3 == formula.length() || !isFormulaIdentPart(formula.charAt(i + 3)))) {
                return "不支持花括号外的 grp 坐标；指标参数必须写成 "
                        + "{grp.unit.item.指标key.值key}（可再挂目标值等属性）";
            }
        }
        return null;
    }

    private static boolean isFormulaIdentPart(char c) {
        return c == '_' || Character.isLetterOrDigit(c);
    }

    /**
     * 方案包 A 段的包级跨指标类型补查：查不到的邻居/值槽跳过（存在性由 B 段按同组上下文检查）。
     */
    public static String checkCrossScoreValueTypes(String ownIndkey, String formula,
                                                    Map<String, List<PerfIvalue>> valuesByIndkey) {
        return checkCrossScoreValueRefs(ownIndkey, formula, valuesByIndkey, false);
    }

    /**
     * 项目组/方案包 B 段的跨指标全量补查：被引指标必须在同组、值槽必须存在，且类型/属性合法。
     * 本指标坐标由 {@link #checkIndicatorFormula} 负责，此处跳过，避免同一错误重复上报。
     */
    public static String checkGroupCrossScoreValueRefs(String ownIndkey, String formula,
                                                       Map<String, List<PerfIvalue>> valuesByIndkey) {
        return checkCrossScoreValueRefs(ownIndkey, formula, valuesByIndkey, true);
    }

    private static String checkCrossScoreValueRefs(String ownIndkey, String formula,
                                                    Map<String, List<PerfIvalue>> valuesByIndkey,
                                                    boolean requireExisting) {
        if (StringUtils.isBlank(formula) || valuesByIndkey == null) {
            return null;
        }
        Matcher m = SCOREFORMULA_ITEM_REF.matcher(formula);
        while (m.find()) {
            String[] segs = m.group(1).split("\\.", -1);
            if (segs.length < 2 || segs.length > 3 || segs[0].equalsIgnoreCase(ownIndkey)) {
                continue;
            }
            List<PerfIvalue> refValues = valuesByIndkey.get(segs[0]);
            if (refValues == null) {
                if (requireExisting) {
                    return "公式引用了本组不存在的指标「" + segs[0] + "」";
                }
                continue;
            }
            PerfIvalue refValue = null;
            for (PerfIvalue v : refValues) {
                if (segs[1].equals(v.getValuekey())) {
                    refValue = v;
                    break;
                }
            }
            if (refValue == null) {
                if (requireExisting) {
                    return "指标「" + segs[0] + "」不存在值槽「" + segs[1] + "」";
                }
                continue;
            }
            String attr = segs.length == 3 ? segs[2] : null;
            String valueRefError = checkScoreValueRef(refValue, attr);
            if (valueRefError != null) {
                return "指标「" + segs[0] + "」" + valueRefError;
            }
        }
        return null;
    }

    /*---------------- 挂接覆盖公式（五段式）组内全量校验 ----------------*/

    /** 组内挂接公式视图（存在性/环检测最小输入；formula=生效公式，null/空=无公式） */
    public record GitemFormula(String indkey, String formula) {
    }

    /**
     * 挂接覆盖公式组内校验：先过指标公式同口径（文法/函数白名单/本指标值存在性/Aviator 编译），
     * 再校验五段式坐标的跨指标引用——引用的指标必须在同组挂接中、值槽必须在该指标值定义内。
     *
     * @param ownIndkey      当前挂接的指标 key
     * @param formula        非空覆盖公式
     * @param valuesByIndkey 同组全部挂接指标 indkey → 值定义（本指标也在其中）
     * @return null=通过；非空=中文错误消息（与 checkIndicatorFormula 同契约，调用方决定抛错或进 Bucket）
     */
    public static String checkGitemFormula(String ownIndkey, String formula,
                                           Map<String, List<PerfIvalue>> valuesByIndkey) {
        String baseError = checkIndicatorFormula(formula, ownIndkey,
                valuesByIndkey.getOrDefault(ownIndkey, List.of()));
        if (baseError != null) {
            return baseError;
        }
        Matcher m = SCOREFORMULA_ITEM_REF.matcher(formula);
        while (m.find()) {
            String[] segs = m.group(1).split("\\.", -1);
            if (segs.length < 2) {
                continue;//形态错误已由 checkIndicatorFormula 拦截
            }
            String refIndkey = segs[0];
            String refValuekey = segs[1];
            if (ownIndkey.equals(refIndkey)) {
                continue;//本指标坐标的值槽存在性已在 checkIndicatorFormula 内校验（自引是合法形态，非环）
            }
            List<PerfIvalue> refValues = valuesByIndkey.get(refIndkey);
            if (refValues == null) {
                return "覆盖公式引用了本组不存在的指标「" + refIndkey + "」";
            }
            PerfIvalue refValue = null;
            for (PerfIvalue v : refValues) {
                if (refValuekey.equals(v.getValuekey())) {
                    refValue = v;
                    break;
                }
            }
            if (refValue == null) {
                return "指标「" + refIndkey + "」不存在值槽「" + refValuekey + "」";
            }
            String attr = segs.length == 3 ? segs[2] : null;
            String valueRefError = checkScoreValueRef(refValue, attr);
            if (valueRefError != null) {
                return "指标「" + refIndkey + "」" + valueRefError;
            }
        }
        return null;
    }

    /**
     * 组内挂接公式依赖环检测（DFS 三色）：生效公式引用同组<b>其他</b>指标形成多节点环（A→B→A）即硬拦。
     * 组外指标（不在入参内）不参与组内环。
     *
     * <p>自引（公式引用本指标自己的值槽，如 {grp.unit.item.i003.v004}）是 R23 合法形态——
     * 值槽是人工录入的原始输入、指标分是计算结果，用自己的输入算自己的结果不构成"得分依赖得分"的环，
     * 值槽存在性已由 {@link #checkIndicatorFormula} 校验，故建图时跳过自引边，不进依赖图。
     */
    public static void checkGitemCycle(List<GitemFormula> formulas) {
        Map<String, List<String>> deps = new LinkedHashMap<>();
        for (GitemFormula f : formulas) {
            List<String> refs = new ArrayList<>();
            if (f.formula() != null && !f.formula().isBlank()) {
                Matcher m = SCOREFORMULA_ITEM_REF.matcher(f.formula());
                while (m.find()) {
                    String[] segs = m.group(1).split("\\.", -1);
                    if (segs.length >= 2) {
                        //自引边不入图（本指标值槽→本指标得分=原始输入算结果，非循环依赖）；
                        //大小写口径与 checkIndicatorFormula 的本指标判定一致
                        if (!f.indkey().equalsIgnoreCase(segs[0])) {
                            refs.add(segs[0]);
                        }
                    }
                }
            }
            deps.put(f.indkey(), refs);
        }
        Set<String> white = new LinkedHashSet<>(deps.keySet());
        Set<String> gray = new LinkedHashSet<>();
        Set<String> black = new LinkedHashSet<>();
        for (String start : new ArrayList<>(deps.keySet())) {
            if (white.contains(start)) {
                dfsCycle(start, deps, white, gray, black, new ArrayList<>());
            }
        }
    }

    private static void dfsCycle(String node, Map<String, List<String>> deps,
                                 Set<String> white, Set<String> gray, Set<String> black,
                                 List<String> path) {
        white.remove(node);
        gray.add(node);
        path.add(node);
        for (String next : deps.getOrDefault(node, List.of())) {
            if (!deps.containsKey(next)) {
                continue;//组外引用不参与组内环
            }
            if (gray.contains(next)) {
                int from = path.indexOf(next);
                List<String> cycle = new ArrayList<>(path.subList(from, path.size()));
                cycle.add(next);
                throw new RuntimeException("指标得分公式存在循环引用：" + String.join("→", cycle));
            }
            if (white.contains(next)) {
                dfsCycle(next, deps, white, gray, black, path);
            }
        }
        gray.remove(node);
        black.add(node);
        path.remove(path.size() - 1);
    }

    /** 三级目标值三档属性（unit 是计量单位、不属目标值，故不在此列） */
    private static final Set<String> TARGET_VALUE_ATTRS = Set.of("targetval", "baseval", "stretchval");

    /** 得分公式中的一个三级目标值引用：指标 key + 值槽 key + 属性档（targetval/baseval/stretchval） */
    public record TargetAttrRef(String indkey, String valuekey, String attr) {
    }

    /**
     * 提取指标得分公式（五段式）中全部三级目标值引用
     * {@code {grp.unit.item.指标key.值key.targetval|baseval|stretchval}}。
     * 只收三档目标值；无属性的裸值坐标与 .unit（单位）不返回。纯静态零依赖，
     * 供方案校验核对"公式引用的目标值是否已在挂接 TARGETJSON 配置"，缺配在引擎期会静默 null→NO_VOTE。
     */
    public static List<TargetAttrRef> extractTargetAttrRefs(String formula) {
        //去重：同一坐标在公式中多次出现只算一个引用，避免校验报告重复刷同一条错误
        Set<TargetAttrRef> refs = new LinkedHashSet<>();
        if (StringUtils.isBlank(formula)) {
            return List.of();
        }
        Matcher m = SCOREFORMULA_ITEM_REF.matcher(formula);
        while (m.find()) {
            String[] segs = m.group(1).split("\\.", -1);
            if (segs.length == 3 && TARGET_VALUE_ATTRS.contains(segs[2])) {
                refs.add(new TargetAttrRef(segs[0], segs[1], segs[2]));
            }
        }
        return new ArrayList<>(refs);
    }

    private PerfFormulaUtils() {
    }

    /** 校验上下文（调用方按项目/组数据批量装配） */
    public static class Ctx {
        /** 本组（自引判定用） */
        public PerfGroup self;
        /** 直接子组（scope=CHILD 用）：grpkey→组 */
        public final Map<String, PerfGroup> childByKey = new LinkedHashMap<>();
        /** 本组单元（scope=CHILD 评价组用：直接下级=单元仅取合计）：unitkey→单元 */
        public final Map<String, PerfEunit> unitByKey = new LinkedHashMap<>();
        /** 本组挂接指标（scope=ITEM 用）：INDKEY→该指标的值清单（ITEM 校验只取 keySet=挂接集） */
        public final Map<String, List<PerfIvalue>> valuesByIndKey = new LinkedHashMap<>();
        /** 项目参数声明 key 集（全部评价组 PARAMJSON 汇总） */
        public Set<String> paramKeys = Set.of();
        /**
         * 结构上永不出分的直接子组（grpkey→组名）：纯收集评价组（无计分挂接）或整棵子树
         * 仅有纯收集评价组的聚合组；CHILD 公式引用即硬拦（2026-11-05 真机拍板方案一）。
         * 引用组伪子组、空聚合子树不入此集——前者运行期数据才知，后者归缺数语义。
         */
        public final Map<String, String> nonScorableChildNames = new LinkedHashMap<>();
    }

    /**
     * 静态校验并归一（trim）。非法直接抛业务异常；null/空白=非法（调用方按 aggr=formula 必填先拦）。
     */
    public static String checkFormula(String raw, Scope scope, Ctx ctx) {
        String f = StringUtils.trimToNull(raw);
        if (f == null) {
            throw new RuntimeException(scope == Scope.CHILD ? "下级汇总选了「公式」，公式表达式必填"
                    : "指标汇总选了「公式」，公式表达式必填");
        }
        if (f.length() > MAX_LEN) {
            throw new RuntimeException("公式长度不能超过 " + MAX_LEN + " 字符");
        }
        checkBrackets(f);
        checkFunctions(f);
        checkUnknownStructures(f);

        Matcher m = VAR_PATTERN.matcher(f);
        while (m.find()) {
            checkToken(m.group(1), scope, ctx);
        }
        //P3-F1：翻译+Aviator 编译层（补"数字/运算符不校验"缺口；坏算术/方括号/函数元数此处拦）
        org.farm2.perf.engine.PerfEngines.get().compileChecked(f);
        return f;
    }

    /**
     * 结构兜底（2026-10-29 审查修复 L3）：VAR/FN 正则只认小写合法形态，手敲 {FOO}/{a b}/SUM(/
     * 未闭合 {grp.x 会静默入库、P3 求值必炸——花括号配对 + 每个 {} 内容须为小写坐标形态。
     */
    private static void checkUnknownStructures(String f) {
        int brace = 0;
        for (int i = 0; i < f.length(); i++) {
            char c = f.charAt(i);
            if (c == '{') {
                brace++;
            } else if (c == '}') {
                brace--;
                if (brace < 0) {
                    throw new RuntimeException("公式花括号不配对（多了右花括号）:" + f);
                }
            }
        }
        if (brace != 0) {
            throw new RuntimeException("公式花括号不配对（少了右花括号）:" + f);
        }
        Matcher bm = Pattern.compile("\\{([^{}]*)}").matcher(f);
        while (bm.find()) {
            String inner = bm.group(1);
            if (!inner.matches("[a-z][a-z0-9_.]*")) {
                throw new RuntimeException("公式含无法识别的变量结构 {" + inner
                        + "}（变量须小写字母开头，仅小写/数字/下划线/点）");
            }
        }
    }

    /** 括号配对粗校（花括号已由正则形态保证，只校小括号） */
    private static void checkBrackets(String f) {
        int depth = 0;
        for (int i = 0; i < f.length(); i++) {
            char c = f.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth < 0) {
                    throw new RuntimeException("公式括号不配对（多了右括号）:" + f);
                }
            }
        }
        if (depth != 0) {
            throw new RuntimeException("公式括号不配对（多了左括号）:" + f);
        }
    }

    /** 函数名白名单（宽形态匹配含大写——大写函数名按未注册拒，防 FN 正则只认小写而静默放行） */
    private static void checkFunctions(String f) {
        Matcher m = Pattern.compile("([A-Za-z_][A-Za-z0-9_]*)\\s*\\(").matcher(f);
        while (m.find()) {
            String fn = m.group(1);
            if (!FUNCTIONS.contains(fn)) {
                throw new RuntimeException("公式含未注册函数「" + fn
                        + "」（函数须蛇形小写；可用：" + String.join("/", FUNCTIONS) + "）");
            }
        }
    }

    /** 单变量引用校验（详设 §3.2-B 穷举形态） */
    private static void checkToken(String path, Scope scope, Ctx ctx) {
        String[] seg = path.split("\\.", -1);
        //固定叶：sheet.coef
        if ("sheet".equals(seg[0])) {
            if (seg.length == 2 && "coef".equals(seg[1])) {
                return;
            }
            throw new RuntimeException("公式变量非法（sheet 下仅支持 coef）:{" + path + "}");
        }
        //外部参数：param.key
        if ("param".equals(seg[0])) {
            if (seg.length == 2 && ctx.paramKeys.contains(seg[1])) {
                return;
            }
            if (seg.length != 2) {
                throw new RuntimeException("公式变量非法（param 仅支持 {param.key}）:{" + path + "}");
            }
            throw new RuntimeException("公式引用了未声明的参数「" + seg[1]
                    + "」，请先在评价组的外部参数中声明（若已在基本信息卡添加，请先保存该卡再保存公式）");
        }
        //指标项权重（第①步 票内，R45）：weight.indkey，仅 ITEM 场景，限本组挂接
        if ("weight".equals(seg[0])) {
            if (scope != Scope.ITEM) {
                throw new RuntimeException("公式变量非法（weight. 仅「指标汇总到评价人」公式可用，"
                        + "下级权重请用 {grp.下级key.weight}）:{" + path + "}");
            }
            if (seg.length != 2) {
                throw new RuntimeException("公式变量非法（weight 仅支持 {weight.指标key}）:{" + path + "}");
            }
            if (!ctx.valuesByIndKey.containsKey(seg[1])) {
                throw new RuntimeException("公式引用权重的指标「" + seg[1]
                        + "」未挂接到本组（权重变量只能引用本组挂接指标）");
            }
            return;
        }
        //指标项得分（第①步 票内）：ind.indkey，仅 ITEM 场景
        if ("ind".equals(seg[0])) {
            if (scope != Scope.ITEM) {
                throw new RuntimeException("公式变量非法（ind. 仅「指标汇总到评价人」公式可用）:{" + path + "}");
            }
            if (seg.length != 2) {
                throw new RuntimeException("公式变量非法（ind 仅支持 {ind.指标key}）:{" + path + "}");
            }
            if (!ctx.valuesByIndKey.containsKey(seg[1])) {
                throw new RuntimeException("公式引用的指标「" + seg[1]
                        + "」未挂接到本组（指标汇总公式只能引用本组挂接指标的本票得分）");
            }
            return;
        }
        //原始值槽（F7-S2 票内公式）：val.indkey.valuekey，仅 ITEM 场景，限本组挂接的数字/选项型值
        if ("val".equals(seg[0])) {
            if (scope != Scope.ITEM) {
                throw new RuntimeException("公式变量非法（val. 仅「指标汇总到评价人」公式可用，"
                        + "下级汇总请用 {grp.下级key.total}）:{" + path + "}");
            }
            if (seg.length != 3) {
                throw new RuntimeException("公式变量非法（val 仅支持 {val.指标key.值key}）:{" + path + "}");
            }
            List<PerfIvalue> vals = ctx.valuesByIndKey.get(seg[1]);
            if (vals == null) {
                throw new RuntimeException("公式引用原始值的指标「" + seg[1]
                        + "」未挂接到本组（原始值变量只能引用本组挂接指标）");
            }
            PerfIvalue target = null;
            for (PerfIvalue v : vals) {
                if (seg[2].equals(v.getValuekey())) {
                    target = v;
                    break;
                }
            }
            if (target == null) {
                throw new RuntimeException("指标「" + seg[1] + "」不存在值槽「" + seg[2]
                        + "」（请用变量树点插，勿手敲 key）");
            }
            if (!PerfValueType.SCORABLE.contains(target.getValuetype())) {
                throw new RuntimeException("值槽「" + target.getName() + "」为非数值型（文本/日期/附件不能参与数值公式），"
                        + "仅数字/选项单选型值可被 val 引用");
            }
            return;
        }
        //组坐标：grp.xxx...（仅 CHILD——票级公式不跨评价人，组/单元维度属第③步）
        if (!"grp".equals(seg[0]) || seg.length < 3) {
            throw new RuntimeException("公式变量非法（仅支持 "
                    + (scope == Scope.ITEM ? "ind./weight./val./param./sheet." : "grp./param./sheet.")
                    + " 开头的坐标）:{" + path + "}");
        }
        if (scope == Scope.ITEM) {
            throw new RuntimeException("指标汇总公式不支持组级坐标 {grp.*}——那是「单元/子组汇总到评价组」公式的变量；"
                    + "本公式按每个评价人票内各指标项得分合成，请用 {ind.指标key}:{" + path + "}");
        }
        String key = seg[1];
        //禁自引（本组 key 出现在坐标第二段；本组 total 不进变量树，§3.2）
        if (ctx.self != null && key.equals(ctx.self.getGrpkey())) {
            throw new RuntimeException("公式不能引用本组「" + key + "」（无自环；本组汇总由默认聚合表达）");
        }
        checkChildToken(seg, ctx);
    }

    /**
     * CHILD 场景（下级汇总随组型有两类直接下级）：
     * 聚合组/根组→直接子组（total/maxscore/initscore）；评价组→本组单元（仅 total）。
     */
    private static void checkChildToken(String[] seg, Ctx ctx) {
        String key = seg[1];
        PerfGroup child = ctx.childByKey.get(key);
        if (child != null) {
            //纯收集子组（结构上永不出分）：配置期硬拦，避免公式保存成功却在运行期整条无分
            String nonScorableName = ctx.nonScorableChildNames.get(key);
            if (nonScorableName != null) {
                throw new RuntimeException("公式引用的子组「" + nonScorableName + "（" + key
                        + "）」为纯收集组（无计分指标，结构上永不出分），不能在公式中引用，请移除该变量");
            }
            if (seg.length != 3 || !GROUP_BUILTINS.contains(seg[2])) {
                throw new RuntimeException("下级分组仅可取 total/maxscore/initscore/weight:{grp."
                        + key + ".total}");
            }
            return;
        }
        //评价组的直接下级=评分单元，CHILDAGGR 公式可取单元合计与权重
        if (ctx.unitByKey.containsKey(key)) {
            if (seg.length != 3 || (!"total".equals(seg[2]) && !"weight".equals(seg[2]))) {
                throw new RuntimeException("评分单元在下级汇总中仅可取 .total/.weight（要引指标值请用「指标汇总公式」）:{grp."
                        + key + ".total}");
            }
            return;
        }
        throw new RuntimeException("公式只能引用直接下级（子组/本组评分单元/引用组的被引项目），「" + key
                + "」不在直接下级中（跨层引用请拆分组结构表达）");
    }

    /**
     * 组是否含计分挂接（与引擎 GroupTreeEvaluator.hasScorableItem 同口径）：
     * 任一挂接指标存在数字(3)/单选(11)且非佐证(ISASSIST≠1)的值。
     */
    public static boolean hasScorableItem(String groupId,
                                          Map<String, List<PerfGitem>> gitemsByGroup,
                                          Map<String, List<PerfIvalue>> valuesByIndid) {
        for (PerfGitem gi : gitemsByGroup.getOrDefault(groupId, List.of())) {
            for (PerfIvalue v : valuesByIndid.getOrDefault(gi.getIndid(), List.of())) {
                if (!"1".equals(v.getIsassist()) && PerfValueType.SCORABLE.contains(v.getValuetype())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 计算 self 直接子组中「结构上永不出分」者（grpkey→组名），供 CHILD 公式配置期硬拦。
     * 口径：子树含评价组（GROUPTYPE=2）且全树无任何计分挂接=纯收集；空聚合子树（连评价组都没有）
     * 与引用组（GROUPTYPE=3）分支不判定——前者运行期归 FORMULA_CHILD_MISSING 缺数语义，
     * 后者被引项目数据运行期才知道。
     *
     * @param allGroups       项目内全部分组（按 parentid 组树）
     * @param hasScorableItem 组 ID→是否含计分挂接（调用方按 DAO/内存索引装配，口径同引擎）
     */
    public static Map<String, String> collectNonScorableChildren(
            PerfGroup self, List<PerfGroup> allGroups,
            Predicate<String> hasScorableItem) {
        Map<String, List<PerfGroup>> byParent = new LinkedHashMap<>();
        for (PerfGroup g : allGroups) {
            byParent.computeIfAbsent(g.getParentid(), k -> new ArrayList<>()).add(g);
        }
        Map<String, String> nonScorable = new LinkedHashMap<>();
        for (PerfGroup child : byParent.getOrDefault(self.getId(), List.of())) {
            if ("3".equals(child.getGrouptype())) {
                continue;
            }
            if (subtreeContainsEvalGroup(child, byParent)
                    && !subtreeHasScorable(child, byParent, hasScorableItem)) {
                nonScorable.put(child.getGrpkey(), child.getName());
            }
        }
        return nonScorable;
    }

    /** 子树是否含评价组（GROUPTYPE=2；引用组分支不计入） */
    private static boolean subtreeContainsEvalGroup(PerfGroup node, Map<String, List<PerfGroup>> byParent) {
        if ("2".equals(node.getGrouptype())) {
            return true;
        }
        for (PerfGroup c : byParent.getOrDefault(node.getId(), List.of())) {
            if ("3".equals(c.getGrouptype())) {
                continue;
            }
            if (subtreeContainsEvalGroup(c, byParent)) {
                return true;
            }
        }
        return false;
    }

    /** 子树内是否存在可出分评价组（任一组含计分挂接；引用组分支跳过） */
    private static boolean subtreeHasScorable(PerfGroup node, Map<String, List<PerfGroup>> byParent,
                                              Predicate<String> hasScorableItem) {
        if (hasScorableItem.test(node.getId())) {
            return true;
        }
        for (PerfGroup c : byParent.getOrDefault(node.getId(), List.of())) {
            if ("3".equals(c.getGrouptype())) {
                continue;
            }
            if (subtreeHasScorable(c, byParent, hasScorableItem)) {
                return true;
            }
        }
        return false;
    }

    /** 工具：从各组 PARAMJSON 串汇总项目参数声明 key（损坏串跳过，E12 保存期会拦） */
    public static List<String> collectParamKeys(List<String> paramJsonList) {
        List<String> keys = new ArrayList<>();
        for (String raw : paramJsonList) {
            if (StringUtils.isBlank(raw)) {
                continue;
            }
            try {
                com.alibaba.fastjson2.JSONArray arr = com.alibaba.fastjson2.JSON.parseArray(raw);
                for (Object o : arr) {
                    if (o instanceof Map<?, ?> m && m.get("key") != null) {
                        keys.add(String.valueOf(m.get("key")));
                    }
                }
            } catch (Exception ignored) {
                //损坏串由 E12 保存期拦截，汇总阶段跳过
            }
        }
        return keys;
    }
}
