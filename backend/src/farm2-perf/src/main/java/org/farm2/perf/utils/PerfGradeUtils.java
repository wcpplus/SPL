package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;

import com.alibaba.fastjson2.JSONWriter;
import org.farm2.perf.dto.PerfGradeItem;
import org.farm2.perf.engine.PerfEngines;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * GRADEJSON 信封工具（P3-F5 换代；R41 验收重构 v2=**用户模型**：规则三分+分支递归）。
 * <ul>
 *   <li>NOGRADE=1：强制空信封（固定形状）；</li>
 *   <li>NOGRADE=0：grades≥2（档字典）+ distScope 1~4 + gradeTree 非空。树两族：
 *       <b>规则节点</b>（score 分数归类/rank 排序归类/condition 条件归类，children=分支数组）
 *       与 <b>定档叶</b>（leaf，纯 gradeKey，流入即定档）。分支按所属规则带
 *       range〔左闭右开，按分值低→高不重叠，留口合法〕/slot〔ratio 多槽有序·last≤1·rest≤1 末位〕/
 *       expr〔纯编译〕其一，分支内容 node=定档叶或嵌套规则——**无限递归**（64 层工程护栏）；
 *       slot 可带 qualExpr；rank 可带 quotaBase；rounding.quota=HALF_UP（默认）/CEILING/FLOOR；</li>
 *   <li>R42：smallSample（小样本挂起/并段）已移除——"人数少上会"由条件分支 {roster_size}&lt;=N
 *       挂待定档表达；</li>
 *   <li>本类=**保存闸**（无上下文结构校验，含 ENTER 函数名/元数静态闸）；跨结构勾稽归 F4 Validator；
 *       提醒类归前端编辑器；</li>
 *   <li>规范化输出白名单键重拼；PerfRruleUtils.gradeKeysOf 取档 key 口径不变。</li>
 * </ul>
 *
 * @author farm2-perf
 */
public class PerfGradeUtils {

    /** 等次 key：大写字母开头，大写字母/数字/下划线，1~16 位 */
    private static final Pattern GRADE_KEY_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{0,15}$");
    private static final Pattern COLOR_PATTERN = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final Pattern PARAM_KEY_PATTERN = Pattern.compile("^[a-z][a-z0-9_.]{0,63}$");
    private static final Set<String> DIST_SCOPES = Set.of("1", "2", "3", "4");
    private static final Set<String> SLOT_TYPES = Set.of("ratio", "last", "rest");
    private static final Set<String> QUOTA_BASES = Set.of("roster", "pool");
    /**R43：比例名额取整可配——四舍五入（默认）/向上（不足 1 按 1）/向下（严格不超比例）*/
    private static final Set<String> ROUNDING_QUOTA = Set.of("HALF_UP", "CEILING", "FLOOR");
    /** ENTER（树条件/名额资格）函数白名单=标量 7 函数+事件/选项 3 函数（四副本作用域矩阵，互锁单测） */
    private static final Set<String> ENTER_FUNCTIONS = Set.of(
            "sum", "avg", "max", "min", "count", "if", "case_range",
            "has_event", "event_count", "opt_value");
    private static final Pattern FN_ANY_PATTERN = Pattern.compile("([A-Za-z_][A-Za-z0-9_]*)\\s*\\(");
    /** opt_value 反向写法（字符串字面量在左）：AviatorString 比较非 String 类型会静默返不相等，静态拦 */
    private static final Pattern REVERSE_OPT_VALUE = Pattern.compile(
            "(['\"])(?:\\\\.|(?!\\1).)*\\1\\s*(?:==|!=)\\s*opt_value\\s*\\(");
    /** 递归深度工程护栏（算法不设层数上限，防深嵌套 JSON 栈炸的保底拒绝线） */
    private static final int MAX_DEPTH = 64;

    private PerfGradeUtils() {
    }

    /** 不定档空信封（固定形状，顺序稳定；WriteNulls 保留 distScope 等显式 null 键） */
    public static String emptyEnvelope() {
        return JSON.toJSONString(canonicalEmpty(), JSONWriter.Feature.WriteNulls);
    }

    private static Map<String, Object> canonicalEmpty() {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("grades", new ArrayList<>());
        envelope.put("distScope", null);
        envelope.put("gradeTree", new ArrayList<>());
        envelope.put("rounding", null);
        return envelope;
    }

    /**
     * 校验并规范化 GRADEJSON（保存闸）。
     *
     * @param rawJson 前端提交的原始信封 JSON
     * @param nograde 是否不定档（"1"=不定档，忽略 rawJson 直接返回空信封）
     * @return 规范化后的信封 JSON 串
     */
    public static String normalize(String rawJson, String nograde) {
        if ("1".equals(nograde)) {
            return emptyEnvelope();
        }
        if (rawJson == null || rawJson.isBlank()) {
            throw new RuntimeException("等次配置不能为空（不定档项目才允许无等级）");
        }
        JSONObject raw;
        try {
            raw = JSON.parseObject(rawJson);
        } catch (Exception e) {
            throw new RuntimeException("等次配置不是合法 JSON");
        }
        if (raw == null) {
            throw new RuntimeException("等次配置不能为空");
        }
        String distScope = raw.getString("distScope");
        if (distScope == null || !DIST_SCOPES.contains(distScope)) {
            throw new RuntimeException("等次分布范围 distScope 必须为 1全体/2机构/3职等/4机构×职等 之一");
        }
        //---- 档字典（key/名称/颜色/sort；档本身无分数线——分界在分支上）----
        JSONArray gradesRaw = raw.getJSONArray("grades");
        if (gradesRaw == null || gradesRaw.size() < 2) {
            throw new RuntimeException("至少配置 2 个等次");
        }
        List<PerfGradeItem> grades = new ArrayList<>();
        for (int i = 0; i < gradesRaw.size(); i++) {
            JSONObject g = gradesRaw.getJSONObject(i);
            if (g == null) {
                throw new RuntimeException("第 " + (i + 1) + " 个等次格式不合法");
            }
            PerfGradeItem item = new PerfGradeItem();
            String key = g.getString("key");
            String name = g.getString("name");
            if (key == null || !GRADE_KEY_PATTERN.matcher(key).matches()) {
                throw new RuntimeException("等次 key 须大写字母开头的大写字母/数字/下划线(1~16位):" + key);
            }
            if (name == null || name.isBlank()) {
                throw new RuntimeException("等次 " + key + " 的名称不能为空");
            }
            if (name.length() > 256) {
                throw new RuntimeException("等次 " + key + " 的名称超长(256)");
            }
            String color = g.getString("color");
            if (color != null && !color.isBlank() && !COLOR_PATTERN.matcher(color).matches()) {
                throw new RuntimeException("等次 " + key + " 的颜色须为 #rrggbb 形态:" + color);
            }
            Integer sort = g.getInteger("sort");
            if (sort == null) {
                throw new RuntimeException("等次 " + key + " 的排序号不能为空");
            }
            item.setKey(key);
            item.setName(name.trim());
            item.setColor(color == null || color.isBlank() ? null : color);
            item.setSort(sort);
            grades.add(item);
        }
        Set<String> keys = new HashSet<>();
        for (PerfGradeItem g : grades) {
            if (!keys.add(g.getKey())) {
                throw new RuntimeException("等次 key 重复:" + g.getKey());
            }
        }
        List<PerfGradeItem> sorted = new ArrayList<>(grades);
        sorted.sort(Comparator.comparing(PerfGradeItem::getSort));
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).getSort() != i + 1) {
                throw new RuntimeException("等次排序号须从 1 起连续，请用 ↑↓ 调整后保存");
            }
        }
        //---- 分档树 v2：根层=规则/定档叶 有序数组 ----
        JSONArray treeRaw = raw.getJSONArray("gradeTree");
        if (treeRaw == null || treeRaw.isEmpty()) {
            throw new RuntimeException("分档树不能为空（定档项目必须配置人如何流到档）");
        }
        List<Object> tree = validateRuleArray(treeRaw, keys, distScope, "根", 1);
        //---- rounding（smallSample 已随 R42 移除：未知键白名单重拼自动丢弃）----
        Map<String, Object> rounding = validateRounding(raw.get("rounding"));
        //---- 分段机构（distScope=2/4 必填；互不为祖先，R42）----
        List<Object> segmentOrgs = validateSegmentOrgs(raw.getJSONArray("segmentOrgs"), distScope);
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("grades", gradeMaps(sorted));
        envelope.put("distScope", distScope);
        envelope.put("gradeTree", tree);
        envelope.put("rounding", rounding);
        envelope.put("segmentOrgs", segmentOrgs);
        return JSON.toJSONString(envelope, JSONWriter.Feature.WriteNulls);
    }

    /*================================ 树 v2 校验（规则三分+分支递归）================================*/

    /** 一层规则/叶数组（根层；分支内容单子不走路）校验并产出规范化列表 */
    private static List<Object> validateRuleArray(JSONArray arr, Set<String> gradeKeys,
                                                  String distScope, String path, int depth) {
        if (depth > MAX_DEPTH) {
            throw new RuntimeException("分档树嵌套过深（超过 " + MAX_DEPTH + " 层工程护栏）:" + path);
        }
        List<Object> out = new ArrayList<>();
        for (int i = 0; i < arr.size(); i++) {
            JSONObject n = arr.getJSONObject(i);
            String here = path + "[" + (i + 1) + "]";
            if (n == null) {
                throw new RuntimeException("分档树节点 " + here + " 格式不合法");
            }
            out.add(validateRule(n, gradeKeys, distScope, here, depth));
        }
        return out;
    }

    /** 单个规则/定档叶节点校验并产出规范化 Map */
    private static Map<String, Object> validateRule(JSONObject n, Set<String> gradeKeys,
                                                    String distScope, String here, int depth) {
        String type = n.getString("type");
        Map<String, Object> node = new LinkedHashMap<>();
        if ("leaf".equals(type)) {
            String gradeKey = n.getString("gradeKey");
            if (gradeKey == null || !gradeKeys.contains(gradeKey)) {
                throw new RuntimeException("定档节点 " + here + " 引用的等次不存在（" + gradeKey
                        + "），请先在等次清单中配置");
            }
            node.put("type", "leaf");
            node.put("gradeKey", gradeKey);
            return node;
        }
        if ("score".equals(type)) {
            node.put("type", "score");
            node.put("children", validateBranches(n.getJSONArray("children"),
                    "score", gradeKeys, distScope, here, depth + 1));
            return node;
        }
        if ("rank".equals(type)) {
            node.put("type", "rank");
            String quotaBase = n.getString("quotaBase");
            if (quotaBase != null && !QUOTA_BASES.contains(quotaBase)) {
                throw new RuntimeException("排序归类 " + here + " 的配额基数须为 roster（分段）或 pool（池内）");
            }
            if (quotaBase != null) {
                node.put("quotaBase", quotaBase);
            }
            node.put("children", validateBranches(n.getJSONArray("children"),
                    "rank", gradeKeys, distScope, here, depth + 1));
            return node;
        }
        if ("condition".equals(type)) {
            node.put("type", "condition");
            node.put("children", validateBranches(n.getJSONArray("children"),
                    "condition", gradeKeys, distScope, here, depth + 1));
            return node;
        }
        throw new RuntimeException("分档树节点 " + here + " 类型非法（score 分数归类/rank 排序归类/"
                + "condition 条件归类/leaf 定档）:" + type);
    }

    /**
     * 一条归类规则下的分支列表校验并产出规范化：
     * 分支带 range（score，按分值低→高不重叠）/ slot（rank，槽位约束）/ expr（condition，纯编译）其一，
     * node=定档叶或嵌套规则（递归 validateRule）。
     */
    private static List<Object> validateBranches(JSONArray arr, String ruleType,
                                                 Set<String> gradeKeys, String distScope,
                                                 String path, int depth) {
        if (depth > MAX_DEPTH) {
            throw new RuntimeException("分档树嵌套过深（超过 " + MAX_DEPTH + " 层工程护栏）:" + path);
        }
        if (arr == null || arr.isEmpty()) {
            throw new RuntimeException(ruleLabel(ruleType) + " " + path + " 至少要有一个分支"
                    + "（分数区间/槽位/条件）");
        }
        List<Object> out = new ArrayList<>();
        BigDecimal prevHi = null;
        boolean seenLast = false;
        int restIndex = -1;
        for (int i = 0; i < arr.size(); i++) {
            JSONObject b = arr.getJSONObject(i);
            String here = path + "分支" + (i + 1);
            if (b == null) {
                throw new RuntimeException("分档树节点 " + here + " 格式不合法");
            }
            Map<String, Object> branch = new LinkedHashMap<>();
            if ("score".equals(ruleType)) {
                BigDecimal[] range = validateRange(b, here);
                List<Object> r = new ArrayList<>();
                r.add(range[0]);
                r.add(range[1]);
                branch.put("range", r);
                //同池区间按序不重叠（衔接=相等合法；留口合法〔编辑器提醒〕；重叠/倒序拒）
                if (prevHi != null && range[0] != null && range[0].compareTo(prevHi) < 0) {
                    throw new RuntimeException(ruleLabel(ruleType) + " " + path + " 的分支 " + (i + 1)
                            + " 区间与前一分支重叠或顺序颠倒（区间须按分值从低到高排列）");
                }
                if (range[1] != null) {
                    prevHi = range[1];
                }
            } else if ("rank".equals(ruleType)) {
                if (restIndex >= 0) {
                    throw new RuntimeException("兜底名额之后的分支 " + here + " 不合法——兜底必须排在最后");
                }
                String currentSlot = slotType(b);
                //末位名额（倒序取人）之后只允许兜底名额；比例名额必须排在末位名额之前（R02 审查补洞）
                if (seenLast && !"rest".equals(currentSlot)) {
                    throw new RuntimeException(ruleLabel(ruleType) + " " + path + " 的分支 " + (i + 1)
                            + " 非法：末位名额之后只允许兜底名额（比例名额须排在末位名额之前）");
                }
                validateSlot(b, branch, here, seenLast);
                if ("last".equals(currentSlot)) {
                    seenLast = true;
                }
                if ("rest".equals(currentSlot)) {
                    restIndex = i;
                }
            } else {
                String expr = b.getString("expr");
                if (expr == null || expr.isBlank()) {
                    throw new RuntimeException("条件归类 " + path + " 的分支 " + (i + 1)
                            + " 缺少条件表达式 expr");
                }
                compileExpr(expr, here);
                branch.put("expr", expr.trim());
            }
            //分支内容：定档叶或嵌套规则
            JSONObject content = b.getJSONObject("node");
            if (content == null) {
                throw new RuntimeException("分支 " + here + " 缺少内容（挂定档或嵌套规则）");
            }
            branch.put("node", validateRule(content, gradeKeys, distScope, here, depth + 1));
            out.add(branch);
        }
        //rank 收尾：rest 必须在末位
        if ("rank".equals(ruleType) && restIndex >= 0 && restIndex != arr.size() - 1) {
            throw new RuntimeException("兜底名额（rest）必须排在" + ruleLabel(ruleType) + " " + path + " 的最后一位");
        }
        return out;
    }

    private static String ruleLabel(String ruleType) {
        switch (ruleType) {
            case "score": return "分数归类";
            case "rank": return "排序归类";
            default: return "条件归类";
        }
    }

    /** score 分支区间 [lo,hi) 左闭右开；null=无界；双端有值须 lo<hi */
    private static BigDecimal[] validateRange(JSONObject b, String here) {
        JSONArray r = b.getJSONArray("range");
        if (r == null || r.size() != 2) {
            throw new RuntimeException("分数分支 " + here + " 缺少区间 range:[下限,上限)（null=无界）");
        }
        BigDecimal lo = parseScore(r.get(0), here, "下限");
        BigDecimal hi = parseScore(r.get(1), here, "上限");
        if (lo == null && hi == null) {
            throw new RuntimeException("分数分支 " + here + " 的区间不能两端都空");
        }
        if (lo != null && hi != null && lo.compareTo(hi) >= 0) {
            throw new RuntimeException("分数分支 " + here + " 的区间下限须小于上限（左闭右开）");
        }
        return new BigDecimal[]{lo, hi};
    }

    private static String slotType(JSONObject b) {
        JSONObject slot = b.getJSONObject("slot");
        return slot == null ? null : slot.getString("type");
    }

    /** rank 分支名额：ratio（maxRatio 字面量）/last n/rest 兜底 + 可选 qualExpr */
    private static void validateSlot(JSONObject b, Map<String, Object> branch, String here,
                                     boolean seenLast) {
        JSONObject slot = b.getJSONObject("slot");
        if (slot == null) {
            throw new RuntimeException("排序分支 " + here + " 缺少名额 slot（ratio 比例/last 末位/rest 兜底）");
        }
        String type = slot.getString("type");
        if (type == null || !SLOT_TYPES.contains(type)) {
            throw new RuntimeException("排序分支 " + here + " 名额类型须为 ratio/last/rest:" + type);
        }
        Map<String, Object> slotOut = new LinkedHashMap<>();
        slotOut.put("type", type);
        if ("ratio".equals(type)) {
            BigDecimal maxRatio = parseRatio(slot.get("maxRatio"), here, "maxRatio");
            if (maxRatio == null) {
                throw new RuntimeException("分支 " + here + " 的比例名额缺少比例值 maxRatio");
            }
            slotOut.put("maxRatio", maxRatio);
        } else if ("last".equals(type)) {
            if (seenLast) {
                throw new RuntimeException("排序归类内末位名额（last）至多一个:" + here);
            }
            Integer cnt = slot.getInteger("n");
            if (cnt == null || cnt < 1) {
                throw new RuntimeException("分支 " + here + " 的末位名额 n 须为 ≥1 的整数");
            }
            slotOut.put("n", cnt);
        }
        branch.put("slot", slotOut);
        //名额资格（可选；高档禁入类）
        String qualExpr = b.getString("qualExpr");
        if (qualExpr != null && !qualExpr.isBlank()) {
            compileExpr(qualExpr, here + " 名额资格 qualExpr");
            branch.put("qualExpr", qualExpr.trim());
        }
    }

    /** 比例值域 (0,1]，小数 ≤4 */
    private static BigDecimal parseRatio(Object val, String here, String label) {
        if (val == null) {
            return null;
        }
        BigDecimal bd;
        try {
            bd = new BigDecimal(val.toString().trim());
        } catch (NumberFormatException e) {
            throw new RuntimeException("分支 " + here + " 的 " + label + " 不是数字:" + val);
        }
        if (bd.stripTrailingZeros().scale() > 4) {
            throw new RuntimeException("分支 " + here + " 的 " + label + " 小数位不能超过 4 位");
        }
        if (bd.signum() <= 0 || bd.compareTo(BigDecimal.ONE) > 0) {
            throw new RuntimeException("分支 " + here + " 的 " + label + " 须在 (0,1] 之间:" + bd);
        }
        return bd;
    }

    /** 分数线数值：小数位 ≤2（系统默认精度） */
    private static BigDecimal parseScore(Object val, String here, String label) {
        if (val == null) {
            return null;
        }
        BigDecimal bd;
        try {
            bd = new BigDecimal(val.toString().trim());
        } catch (NumberFormatException e) {
            throw new RuntimeException("分支 " + here + " 的分数" + label + "不是数字:" + val);
        }
        if (bd.stripTrailingZeros().scale() > 2) {
            throw new RuntimeException("分支 " + here + " 的分数" + label + "小数位不能超过 2 位");
        }
        return bd;
    }

    /**
     * ENTER 表达式试编译（设计期编辑器"校验"按钮/保存前远程校验用）。
     *
     * <p>与保存闸 {@link #compileExpr} 同一把尺子（长度+opt_value 反写+函数白名单+
     * 元数+Aviator 纯编译），但不抛异常：编译失败也走正常返回，便于 Controller 以
     * HTTP 200 + {valid:false,error:中文原因} 结构化应答，前端就地显错而非全局报错。
     *
     * @return null=校验通过；非空=中文错误消息
     */
    public static String checkEnterExpr(String expr) {
        if (expr == null || expr.isBlank()) {
            return "条件表达式为空";
        }
        try {
            compileExpr(expr, "试编译");
            return null;
        } catch (RuntimeException e) {
            //null message 兜底：契约是 null=通过，未包装异常（如裸 NPE）不得翻转成 valid=true
            return StringUtils.defaultIfBlank(e.getMessage(), "表达式校验异常，请联系管理员");
        }
    }

    /**
     * ENTER 表达式校验（无上下文）：长度+函数名白名单（compile 不校函数存在性）+
     * has_event/event_count/opt_value 元数（compile 不校元数）+opt_value 反向写法拦截
     * +Aviator 纯编译；坐标/param 勾稽归 F4 Validator。
     */
    private static void compileExpr(String expr, String here) {
        if (expr.length() > 2048) {
            throw new RuntimeException("条件表达式超长(2048):" + here);
        }
        if (REVERSE_OPT_VALUE.matcher(expr).find()) {
            throw new RuntimeException("分支 " + here + " 的条件写法非法：opt_value() 必须在比较运算符左侧"
                    + "（正确：opt_value('指标','值')!='值'；反写会被静默判假）");
        }
        Matcher fnm = FN_ANY_PATTERN.matcher(expr);
        while (fnm.find()) {
            String fn = fnm.group(1);
            if (!ENTER_FUNCTIONS.contains(fn)) {
                throw new RuntimeException("分支 " + here + " 的条件含未注册函数「" + fn
                        + "」（树条件可用：sum/avg/max/min/count/if/case_range/"
                        + "has_event/event_count/opt_value）");
            }
            int[] arity = org.farm2.perf.engine.fn.PerfGradeFunctions.arityRange(fn);
            if (arity != null) {
                int argc = topLevelArgs(expr, fnm.end() - 1);
                if (argc < arity[0] || argc > arity[1]) {
                    throw new RuntimeException("分支 " + here + " 的函数 " + fn + " 参数个数非法"
                            + (arity[0] == arity[1] ? "（须 " + arity[0] + " 个）"
                            : "（须 " + arity[0] + "~" + arity[1] + " 个）")
                            + "，实际 " + argc + " 个");
                }
            }
        }
        try {
            PerfEngines.get().compileChecked(expr);
        } catch (Exception e) {
            throw new RuntimeException("分支 " + here + " 的条件表达式不合法："
                    + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    /** 数某函数调用括号内的顶层参数个数（跳引号/嵌套括号；openParen= '(' 下标，空参=0） */
    private static int topLevelArgs(String expr, int openParen) {
        int depth = 0;
        int commas = 0;
        for (int i = openParen; i < expr.length(); i++) {
            char c = expr.charAt(i);
            if (c == '\'' || c == '"') {
                char quote = c;
                i++;
                while (i < expr.length()) {
                    char q = expr.charAt(i);
                    if (q == '\\') {
                        i++;
                    } else if (q == quote) {
                        break;
                    }
                    i++;
                }
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    //空参判定（has_event() 之类）：'(' 与 ')' 间只有空白时返回 0，
                    //否则 commas+1；旧实现空参误返 1，致零参调用逃过元数闸、运行期才炸
                    return (commas == 0 && expr.substring(openParen + 1, i).isBlank())
                            ? 0 : commas + 1;
                }
            } else if (c == ',' && depth == 1) {
                commas++;
            }
        }
        return commas + 1;//括号未闭合（编译层会拦），给个不炸计数
    }

    private static Map<String, Object> validateRounding(Object raw) {
        if (raw == null) {
            return null;
        }
        JSONObject r = raw instanceof JSONObject ? (JSONObject) raw : null;
        if (r == null) {
            throw new RuntimeException("rounding 须为对象 {quota:\"HALF_UP|CEILING|FLOOR\"}");
        }
        String quota = r.getString("quota");
        if (quota == null || !ROUNDING_QUOTA.contains(quota)) {
            throw new RuntimeException(
                    "rounding.quota 仅支持 HALF_UP（四舍五入）/CEILING（向上取整，不足1按1）/FLOOR（向下取整）");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("quota", quota);
        return out;
    }

    /**
     * 分段机构校验（distScope=2/4 必填、互不为祖先）。
     * treecode 为前端提交值的初校；运行期 service 层按 DAO 权威值重算（防直调/陈旧数据）。
     */
    private static List<Object> validateSegmentOrgs(JSONArray arr, String distScope) {
        boolean needOrg = "2".equals(distScope) || "4".equals(distScope);
        if (!needOrg) {
            return new ArrayList<>();
        }
        if (arr == null || arr.isEmpty()) {
            throw new RuntimeException("按机构/机构×岗位分布时必须选择分段机构（勾选的各机构互为独立段，不可包含）");
        }
        List<String[]> codes = new ArrayList<>();//{treecode,name}
        List<Object> out = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < arr.size(); i++) {
            JSONObject s = arr.getJSONObject(i);
            String here = "分段机构[" + (i + 1) + "]";
            if (s == null) {
                throw new RuntimeException(here + " 格式不合法");
            }
            String id = s.getString("id");
            String name = StringUtils.defaultIfBlank(s.getString("name"), id);
            String treecode = s.getString("treecode");
            if (id == null || id.isBlank()) {
                throw new RuntimeException(here + " 缺少机构 ID");
            }
            if (!ids.add(id)) {
                throw new RuntimeException("分段机构重复选择:" + name);
            }
            if (treecode == null || treecode.isBlank()) {
                throw new RuntimeException(here + " 缺少机构层级路径（treecode），请重新选择机构");
            }
            for (String[] prev : codes) {
                if (treecode.startsWith(prev[0]) || prev[0].startsWith(treecode)) {
                    throw new RuntimeException("分段机构不能存在包含关系：「" + prev[1] + "」与「" + name
                            + "」互为祖先/后代（一个人只能属于一个段，请去掉上级或下级机构）");
                }
            }
            codes.add(new String[]{treecode, name});
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("name", name);
            m.put("treecode", treecode);
            out.add(m);
        }
        return out;
    }

    private static List<Map<String, Object>> gradeMaps(List<PerfGradeItem> sorted) {
        List<Map<String, Object>> gradeList = new ArrayList<>();
        for (PerfGradeItem g : sorted) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", g.getKey());
            m.put("name", g.getName());
            m.put("color", g.getColor());
            m.put("sort", g.getSort());
            gradeList.add(m);
        }
        return gradeList;
    }
}
