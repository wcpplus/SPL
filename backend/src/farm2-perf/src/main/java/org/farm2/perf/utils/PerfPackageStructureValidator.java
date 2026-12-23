package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.constant.PerfGroupType;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.dto.package_dto.PerfPackageFormat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 方案包结构自洽校验（导出装配与导入解析共用的单一规则源）。
 * <p>
 * 背景：包内引用全部业务键化（grpkey/unitkey/indkey/360 组名），跨库分发前必须保证
 * 这些键在包内闭合，否则坏包流入目标库要到导入时才暴露。导出端装配收尾跑一遍可把
 * 坏包拦在产出之前；导入端再跑一遍防绕过/防手工篡改。
 * <p>
 * 纯 JDK+fastjson2 实现、无 Spring 依赖：入参用 Map/List 抽象，装配期 LinkedHashMap
 * 与导入期 fastjson2 JSONObject（同为 Map）都可直接传入。
 * <p>
 * 规则分两层：引用闭合（父组/挂接/单元/作用域/指标键）与形态合规（key 正则与保留词、
 * 唯一性、枚举白名单、选项结构、父链可达性）。真实导出包的数据都过设计器保存闸，
 * 形态合规规则不会误伤；规则同时是 AI 说明书「预检即阻断」承诺的实际执法点。
 * <p>
 * 返回 {@link PerfPackageIssue}：机器码（{@link PerfPackageErrorCode}，对外稳定契约）
 * + 中文文案（逐字保留历史 errors 字符串，携带具体业务键）。
 *
 * @author farm2-perf
 */
public final class PerfPackageStructureValidator {

    private static final String NONE = "NONE";
    private static final Set<String> SUPPORTED_EVAL_TYPES = Set.of("1", "2", "6");
    /**
     * 周期节奏白名单，与前端 CYCLE_OPTIONS 同源（0周/1月/2季/3半年/4年/5不定期）。
     * 后端无常量类，改动需与前端字典及 AI 说明书码表同步。
     */
    private static final Set<String> SUPPORTED_CYCLE_TYPES = Set.of("0", "1", "2", "3", "4", "5");

    private PerfPackageStructureValidator() {
    }

    /**
     * 校验包内引用闭合与形态合规。
     *
     * @param pkg 完整方案包（Map 形态）
     * @return 问题列表（机器码+中文文案），空列表表示自洽通过
     */
    public static List<PerfPackageIssue> validate(Map<String, Object> pkg) {
        List<PerfPackageIssue> issues = new ArrayList<>();
        if (pkg == null) {
            add(issues, PerfPackageErrorCode.PKG_ROOT_EMPTY, "方案包内容为空");
            return issues;
        }
        if (!(pkg.get(PerfPackageFormat.PROJECT) instanceof Map)) {
            add(issues, PerfPackageErrorCode.PKG_PROJECT_MISSING, "缺少 project 段");
            return issues;
        }
        Map<String, Object> project = asMap(pkg.get(PerfPackageFormat.PROJECT));
        List<Map<String, Object>> groups = asMapList(pkg.get(PerfPackageFormat.GROUPS));
        List<Map<String, Object>> raterGroups = asMapList(pkg.get(PerfPackageFormat.RATER_GROUPS));
        List<Map<String, Object>> gitems = asMapList(pkg.get(PerfPackageFormat.GITEMS));
        List<Map<String, Object>> units = asMapList(pkg.get(PerfPackageFormat.UNITS));
        List<Map<String, Object>> indicators = asMapList(pkg.get(PerfPackageFormat.INDICATORS));

        //⓪ 项目级：周期枚举 + 项目标识形态
        validateProjectShape(pkg, project, issues);

        //① 指标先行：indkey 形态/唯一、值槽形态、值类型白名单、选项结构；产出合法 indkey 集合
        Set<String> indkeys = validateIndicators(indicators, issues);

        //② 分组：grpkey 非空/形态/唯一 + 组类型白名单 + 父子闭合（根=NONE）
        Set<String> grpkeys = validateGroups(groups, issues);

        //③ 360 评价人组名集合（6 型单元按名闭合）：名称非空 + 项目内唯一
        Set<String> raterNames = validateRaterGroups(raterGroups, issues);

        //④ 挂接：grpkey 闭合 + indkey 形态/定义闭合 + 复合唯一 + 加减分作用域闭合
        validateGitems(gitems, grpkeys, indkeys, issues);

        //⑤ 单元：grpkey 闭合 + unitkey 形态/唯一 + 仅 1/2/6 型 + 6 型组名闭合 + 可评/展示指标键闭合
        validateUnits(units, grpkeys, raterNames, indkeys, issues);

        //⑥ 父链可达性：多轮父先子后建组，断链/成环会报「无法定位父级」
        validateGroupReachability(groups, grpkeys, issues);

        //⑦ 可选测试数据段：组行 grpkey 闭合（段内漂移 ID 由零泄漏闸分段策略另作警告，不在此拦）
        for (Map<String, Object> set : asMapList(pkg.get(PerfPackageFormat.TEST_DATA))) {
            String setname = str(set, "setname");
            for (Map<String, Object> row : asMapList(set.get("groups"))) {
                String grpkey = str(row, "grpkey");
                if (!grpkeys.contains(grpkey)) {
                    add(issues, PerfPackageErrorCode.PKG_GRPKEY_DANGLING,
                            "测试数据「" + setname + "」引用了包内不存在的 grpkey:" + grpkey);
                }
            }
        }

        //⑧ 公式静态闸：指标/挂接 scoreformula、组 formula、单元 formulaItem 四宿主，
        //   复用 PerfFormulaUtils——与设计器保存闸、项目体检（E5）同一规则源，配置期结论=导入预检结论
        validateFormulas(pkg, groups, gitems, units, indicators, issues);
        return issues;
    }

    /*--------------------------------- 项目级 ---------------------------------*/

    private static void validateProjectShape(Map<String, Object> pkg, Map<String, Object> project,
                                              List<PerfPackageIssue> issues) {
        String cycletype = str(project, "cycletype");
        if (cycletype == null || !SUPPORTED_CYCLE_TYPES.contains(cycletype)) {
            add(issues, PerfPackageErrorCode.PKG_CYCLETYPE_INVALID,
                    "周期类型 cycletype=\"" + cycletype + "\" 不合法，v1 支持 0周/1月/2季/3半年/4年/5不定期");
        }
        //manifest.sourceProkey 与 project.prokey 给了就校形态（缺失由窗口表单承接，不在此拦）
        Map<String, Object> manifest = asMap(pkg.get(PerfPackageFormat.MANIFEST));
        if (!manifest.isEmpty() && manifest.get("sourceProkey") != null) {
            validateLongKey(str(manifest, "sourceProkey"), "项目标识 sourceProkey", issues);
        }
        String prokey = str(project, "prokey");
        if (!isBlank(prokey)) {
            validateLongKey(prokey, "项目标识 prokey", issues);
        }
    }

    /*--------------------------------- 指标与值槽 ---------------------------------*/

    private static Set<String> validateIndicators(List<Map<String, Object>> indicators,
                                                   List<PerfPackageIssue> issues) {
        Set<String> indkeys = new HashSet<>();
        for (Map<String, Object> ind : indicators) {
            String indkey = str(ind, "indkey");
            if (isBlank(indkey)) {
                add(issues, PerfPackageErrorCode.PKG_KEY_BLANK, "指标存在空 indkey");
                continue;
            }
            validateLongKey(indkey, "指标 indkey", issues);
            if (!indkeys.add(indkey)) {
                add(issues, PerfPackageErrorCode.PKG_INDKEY_DUPLICATE, "indkey 包内重复:" + indkey);
            }
            validateValueSlots(ind, indkey, issues);
        }
        return indkeys;
    }

    private static void validateValueSlots(Map<String, Object> indicator, String indkey,
                                           List<PerfPackageIssue> issues) {
        List<Map<String, Object>> values = asMapList(indicator.get("values"));
        if (values.isEmpty()) {
            add(issues, PerfPackageErrorCode.PKG_INDICATOR_NO_VALUES,
                    "指标「" + indkey + "」缺少 values 值槽，至少配置 1 个");
            return;
        }
        Set<String> valuekeys = new HashSet<>();
        for (Map<String, Object> v : values) {
            String valuekey = str(v, "valuekey");
            if (isBlank(valuekey)) {
                add(issues, PerfPackageErrorCode.PKG_KEY_BLANK,
                        "指标「" + indkey + "」存在空 valuekey");
            } else {
                validateLongKey(valuekey, "指标「" + indkey + "」的值key", issues);
                if (!valuekeys.add(valuekey)) {
                    add(issues, PerfPackageErrorCode.PKG_VALUEKEY_DUPLICATE,
                            "指标「" + indkey + "」的值key在同一指标内重复:" + valuekey);
                }
            }
            String valuetype = str(v, "valuetype");
            if (valuetype == null || !PerfValueType.ALL.contains(valuetype)) {
                add(issues, PerfPackageErrorCode.PKG_VALUETYPE_INVALID,
                        "指标「" + indkey + "」值槽 valuetype=\"" + valuetype
                                + "\" 不合法，支持 1文本/2长文本/3数字/4日期/7附件/11选项单选");
            }
            validateOptions(indkey, v, valuetype, issues);
        }
    }

    /**
     * 选项配置只属于 11 选项单选：对象数组，元素固定 {label,value,score}，
     * value 为 opt_+8 位小写字母数字（与设计器生成口径一致）。
     */
    private static void validateOptions(String indkey, Map<String, Object> valueSlot,
                                        String valuetype, List<PerfPackageIssue> issues) {
        String raw = str(valueSlot, "options");
        boolean hasOptions = !isBlank(raw);
        if (!PerfValueType.OPTION_SINGLE.equals(valuetype)) {
            if (hasOptions) {
                add(issues, PerfPackageErrorCode.PKG_OPTIONS_NOT_ALLOWED,
                        "指标「" + indkey + "」非选项型值槽(valuetype=" + valuetype
                                + ")不允许带 options，选项配置仅 valuetype=11 支持");
            }
            return;
        }
        if (!hasOptions) {
            add(issues, PerfPackageErrorCode.PKG_OPTIONS_MISSING,
                    "指标「" + indkey + "」选项型值槽(valuetype=11)缺少 options 配置");
            return;
        }
        JSONArray options;
        try {
            options = JSON.parseArray(raw);
        } catch (Exception e) {
            add(issues, PerfPackageErrorCode.PKG_OPTIONS_MISSING,
                    "指标「" + indkey + "」options 不是合法 JSON 数组");
            return;
        }
        if (options == null || options.isEmpty()) {
            add(issues, PerfPackageErrorCode.PKG_OPTIONS_MISSING,
                    "指标「" + indkey + "」选项型值槽 options 不能为空数组");
            return;
        }
        Set<String> optionValues = new HashSet<>();
        for (Object o : options) {
            if (!(o instanceof Map<?, ?> opt)) {
                add(issues, PerfPackageErrorCode.PKG_OPTION_SHAPE_INVALID,
                        "指标「" + indkey + "」options 元素必须是对象，实际:" + o);
                continue;
            }
            if (!opt.containsKey("label") || !opt.containsKey("value") || !opt.containsKey("score")) {
                add(issues, PerfPackageErrorCode.PKG_OPTION_SHAPE_INVALID,
                        "指标「" + indkey + "」选项对象必须含 label/value/score 三个键，实际键:" + opt.keySet());
                continue;
            }
            String optionValue = String.valueOf(opt.get("value"));
            if (!PerfKeyValidUtils.isValidOptionValue(optionValue)) {
                add(issues, PerfPackageErrorCode.PKG_OPTION_VALUE_INVALID,
                        "指标「" + indkey + "」选项存值「" + optionValue
                                + "」不符合 opt_+8位小写字母数字形态");
            }
            if (!optionValues.add(optionValue)) {
                add(issues, PerfPackageErrorCode.PKG_OPTION_VALUE_INVALID,
                        "指标「" + indkey + "」选项存值重复:" + optionValue);
            }
        }
    }

    /*--------------------------------- 分组 ---------------------------------*/

    private static Set<String> validateGroups(List<Map<String, Object>> groups,
                                               List<PerfPackageIssue> issues) {
        Set<String> grpkeys = new LinkedHashSet<>();
        for (Map<String, Object> g : groups) {
            String grpkey = str(g, "grpkey");
            if (isBlank(grpkey)) {
                add(issues, PerfPackageErrorCode.PKG_KEY_BLANK, "分组存在空 grpkey");
                continue;
            }
            if (!PerfKeyValidUtils.isValidShortKeyFormat(grpkey) || PerfKeyValidUtils.isReserved(grpkey)) {
                add(issues, PerfPackageErrorCode.PKG_KEY_FORMAT_INVALID,
                        "分组 grpkey「" + grpkey
                                + "」不合规：须小写字母开头的小写字母/数字/下划线 2~16 位且不撞保留词");
            }
            if (!grpkeys.add(grpkey)) {
                add(issues, PerfPackageErrorCode.PKG_GRPKEY_DUPLICATE, "grpkey 包内重复:" + grpkey);
            }
            String grouptype = str(g, "grouptype");
            if (!isBlank(grouptype) && !PerfGroupType.ALL.contains(grouptype)) {
                add(issues, PerfPackageErrorCode.PKG_GROUPTYPE_INVALID,
                        "分组「" + grpkey + "」grouptype=\"" + grouptype
                                + "\" 不合法，支持 1聚合/2环评/3引用/4共评");
            }
        }
        for (Map<String, Object> g : groups) {
            String parent = str(g, "parentGrpkey");
            if (!isBlank(parent) && !NONE.equals(parent) && !grpkeys.contains(parent)) {
                add(issues, PerfPackageErrorCode.PKG_GRPKEY_DANGLING,
                        "分组「" + str(g, "grpkey") + "」的父 grpkey 在包内不存在");
            }
        }
        return grpkeys;
    }

    /** 父链递回 NONE：断链已在闭合阶段报；此处补成环/不可达检测，与导入多轮建组失败文案对齐 */
    private static void validateGroupReachability(List<Map<String, Object>> groups,
                                                   Set<String> grpkeys, List<PerfPackageIssue> issues) {
        Set<String> unreachable = new LinkedHashSet<>();
        for (String grpkey : grpkeys) {
            Set<String> visited = new HashSet<>();
            String cursor = grpkey;
            while (true) {
                if (NONE.equals(cursor) || isBlank(cursor)) {
                    break;
                }
                if (!visited.add(cursor)) {
                    unreachable.add(grpkey);//成环
                    break;
                }
                Map<String, Object> node = findGroup(groups, cursor);
                if (node == null) {
                    unreachable.add(grpkey);//断链（闭合规则已报具体父级，这里只补可达性结论）
                    break;
                }
                cursor = str(node, "parentGrpkey");
            }
        }
        if (!unreachable.isEmpty()) {
            add(issues, PerfPackageErrorCode.PKG_GROUP_UNREACHABLE,
                    "分组树存在无法定位父级的 grpkey:" + unreachable);
        }
    }

    private static Map<String, Object> findGroup(List<Map<String, Object>> groups, String grpkey) {
        for (Map<String, Object> g : groups) {
            if (grpkey.equals(str(g, "grpkey"))) {
                return g;
            }
        }
        return null;
    }

    /*--------------------------------- 360 评价人组 ---------------------------------*/

    private static Set<String> validateRaterGroups(List<Map<String, Object>> raterGroups,
                                                    List<PerfPackageIssue> issues) {
        Set<String> raterNames = new HashSet<>();
        for (Map<String, Object> rg : raterGroups) {
            String name = str(rg, "name");
            if (isBlank(name)) {
                add(issues, PerfPackageErrorCode.PKG_KEY_BLANK, "360 评价人组存在空 name");
                continue;
            }
            if (!raterNames.add(name)) {
                add(issues, PerfPackageErrorCode.PKG_RATER_NAME_DUPLICATE,
                        "360 评价人组名项目内重复:" + name);
            }
        }
        return raterNames;
    }

    /*--------------------------------- 挂接 ---------------------------------*/

    private static void validateGitems(List<Map<String, Object>> gitems, Set<String> grpkeys,
                                       Set<String> indkeys, List<PerfPackageIssue> issues) {
        Set<String> compositeKeys = new HashSet<>();
        for (Map<String, Object> gi : gitems) {
            String grpkey = str(gi, "grpkey");
            String indkey = str(gi, "indkey");
            if (!grpkeys.contains(grpkey)) {
                add(issues, PerfPackageErrorCode.PKG_GRPKEY_DANGLING,
                        "挂接引用了包内不存在的 grpkey:" + grpkey);
            }
            if (isBlank(indkey)) {
                add(issues, PerfPackageErrorCode.PKG_KEY_BLANK,
                        "挂接存在空 indkey（grpkey=" + grpkey + "）");
            } else {
                validateLongKey(indkey, "挂接 indkey", issues);
                if (!indkeys.contains(indkey)) {
                    add(issues, PerfPackageErrorCode.PKG_INDKEY_DANGLING,
                            "挂接引用了包内未在 indicators 段定义的 indkey:" + indkey);
                }
            }
            if (!isBlank(grpkey) && !isBlank(indkey) && !compositeKeys.add(grpkey + "/" + indkey)) {
                add(issues, PerfPackageErrorCode.PKG_GITEM_DUPLICATE,
                        "挂接重复：grpkey=" + grpkey + " indkey=" + indkey + "，同组内同一指标不可重复挂接");
            }
            checkVetoScope(gi, grpkeys, issues);
        }
    }

    /** 加减分规则 action.scope 翻译后为 grpkey 祖先链，须在包内闭合（防御性，装配期翻译失败本已硬抛） */
    private static void checkVetoScope(Map<String, Object> gitem, Set<String> grpkeys,
                                       List<PerfPackageIssue> issues) {
        JSONObject veto = parseOrNull(str(gitem, "vetojson"));
        if (veto == null) {
            return;
        }
        JSONObject action = veto.getJSONObject("action");
        if (action == null) {
            return;
        }
        String scope = action.getString("scope");
        if (!isBlank(scope) && !NONE.equals(scope) && !grpkeys.contains(scope)) {
            add(issues, PerfPackageErrorCode.PKG_GRPKEY_DANGLING,
                    "加减分规则作用域引用了包内不存在的 grpkey:" + scope);
        }
    }

    /*--------------------------------- 单元 ---------------------------------*/

    private static void validateUnits(List<Map<String, Object>> units, Set<String> grpkeys,
                                      Set<String> raterNames, Set<String> indkeys,
                                      List<PerfPackageIssue> issues) {
        Set<String> unitkeys = new HashSet<>();
        for (Map<String, Object> u : units) {
            String unitkey = str(u, "unitkey");
            if (isBlank(unitkey)) {
                add(issues, PerfPackageErrorCode.PKG_KEY_BLANK, "评价单元存在空 unitkey");
            } else {
                if (!PerfKeyValidUtils.isValidShortKeyFormat(unitkey) || PerfKeyValidUtils.isReserved(unitkey)) {
                    add(issues, PerfPackageErrorCode.PKG_KEY_FORMAT_INVALID,
                            "单元 unitkey「" + unitkey
                                    + "」不合规：须小写字母开头的小写字母/数字/下划线 2~16 位且不撞保留词");
                }
                if (!unitkeys.add(unitkey)) {
                    add(issues, PerfPackageErrorCode.PKG_UNITKEY_DUPLICATE,
                            "unitkey 项目内重复:" + unitkey);
                }
            }
            if (!grpkeys.contains(str(u, "grpkey"))) {
                add(issues, PerfPackageErrorCode.PKG_GRPKEY_DANGLING,
                        "单元引用了包内不存在的 grpkey:" + str(u, "grpkey"));
            }
            String evaltype = str(u, "evaltype");
            if (!SUPPORTED_EVAL_TYPES.contains(evaltype)) {
                add(issues, PerfPackageErrorCode.PKG_EVALTYPE_UNSUPPORTED,
                        "单元「" + unitkey + "」类型 " + evaltype + " 不是 v1 支持的 1/2/6 型");
            }
            if ("6".equals(evaltype)) {
                JSONObject ref = parseOrNull(str(u, "evalref"));
                if (ref == null || !raterNames.contains(ref.getString("raterGroupName"))) {
                    add(issues, PerfPackageErrorCode.PKG_RATER_GROUP_DANGLING,
                            "360 单元「" + unitkey + "」引用的评价人组名在包内不存在");
                }
            }
            checkIndicatorKeys(str(u, "ratablejson"), indkeys, "可评指标", unitkey, issues);
            checkIndicatorKeys(str(u, "showvaluejson"), indkeys, "展示指标", unitkey, issues);
        }
    }

    /** ratablejson/showvaluejson 顶层键为 indkey，须全部能在指标段定义中闭合 */
    private static void checkIndicatorKeys(String raw, Set<String> indkeys, String label,
                                           String unitkey, List<PerfPackageIssue> issues) {
        JSONObject json = parseOrNull(raw);
        if (json == null) {
            return;
        }
        for (String key : json.keySet()) {
            if (!indkeys.contains(key)) {
                add(issues, PerfPackageErrorCode.PKG_INDKEY_DANGLING,
                        "单元「" + unitkey + "」的" + label + "引用了包内不存在的 indkey:" + key);
            }
        }
    }

    /*--------------------------------- 公式静态闸（⑧，复用 PerfFormulaUtils） ---------------------------------*/

    /**
     * 四宿主公式校验，规则与设计器保存闸、项目体检 E5 同源（{@link PerfFormulaUtils}）：
     * <ul>
     *   <li>indicators[].scoreformula：五段式指标得分公式（含 R23：多计分值无公式即拦）；</li>
     *   <li>gitems[].scoreformula：挂接覆盖公式（跨指标值槽闭合 + 组内依赖环）；</li>
     *   <li>groups[].formula：配对 childaggr=formula，共评组(4)走 ITEM 作用域、其余走 CHILD；</li>
     *   <li>units[].formulaItem：配对 itemagg=formula，ITEM 作用域。</li>
     * </ul>
     * 包数据无库 ID，按业务键（grpkey/unitkey/indkey/valuekey）装配 {@link PerfFormulaUtils.Ctx}；
     * 单条公式异常不外溢，收成 issue 继续扫其余对象。结构悬空（他处已报）的对象跳过避免重复噪音。
     */
    private static void validateFormulas(Map<String, Object> pkg,
                                         List<Map<String, Object>> groups,
                                         List<Map<String, Object>> gitems,
                                         List<Map<String, Object>> units,
                                         List<Map<String, Object>> indicators,
                                         List<PerfPackageIssue> issues) {
        //—— 索引装配 ——
        Map<String, Map<String, Object>> groupByKey = new LinkedHashMap<>();
        Map<String, List<Map<String, Object>>> childrenByParent = new LinkedHashMap<>();
        for (Map<String, Object> g : groups) {
            String grpkey = str(g, "grpkey");
            if (isBlank(grpkey)) {
                continue;
            }
            groupByKey.put(grpkey, g);
            childrenByParent.computeIfAbsent(str(g, "parentGrpkey"), k -> new ArrayList<>()).add(g);
        }
        Map<String, Map<String, Object>> indicatorByKey = new LinkedHashMap<>();
        Map<String, List<PerfIvalue>> valuesByIndkey = new LinkedHashMap<>();
        for (Map<String, Object> ind : indicators) {
            String indkey = str(ind, "indkey");
            if (isBlank(indkey)) {
                continue;
            }
            indicatorByKey.put(indkey, ind);
            List<PerfIvalue> ivalues = new ArrayList<>();
            for (Map<String, Object> v : asMapList(ind.get("values"))) {
                PerfIvalue iv = new PerfIvalue();
                iv.setValuekey(str(v, "valuekey"));
                iv.setValuetype(str(v, "valuetype"));
                iv.setIsassist(str(v, "isassist"));
                ivalues.add(iv);
            }
            valuesByIndkey.put(indkey, ivalues);
        }
        Map<String, List<Map<String, Object>>> gitemsByGroup = new LinkedHashMap<>();
        for (Map<String, Object> gi : gitems) {
            gitemsByGroup.computeIfAbsent(str(gi, "grpkey"), k -> new ArrayList<>()).add(gi);
        }
        Map<String, List<Map<String, Object>>> unitsByGroup = new LinkedHashMap<>();
        for (Map<String, Object> u : units) {
            unitsByGroup.computeIfAbsent(str(u, "grpkey"), k -> new ArrayList<>()).add(u);
        }
        //项目参数声明 key（全组 paramjson 汇总，与保存闸 findAllByProject 同口径）
        Set<String> paramKeys = new LinkedHashSet<>(PerfFormulaUtils.collectParamKeys(
                groups.stream().map(g -> str(g, "paramjson")).toList()));
        //引用组（3）的伪孩子=refLines 被引项目 prokey 节点
        Map<String, List<String>> refProkeysByGroup = new LinkedHashMap<>();
        for (Map<String, Object> ref : asMapList(pkg.get(PerfPackageFormat.REF_LINES))) {
            refProkeysByGroup.computeIfAbsent(str(ref, "grpkey"), k -> new ArrayList<>())
                    .add(str(ref, "refProkey"));
        }

        //—— A. 指标库得分公式（空公式+多计分值的 R23 规则在工具内判定） ——
        for (Map<String, Object> ind : indicators) {
            String indkey = str(ind, "indkey");
            if (isBlank(indkey)) {
                continue;
            }
            try {
                String formula = str(ind, "scoreformula");
                String err = PerfFormulaUtils.checkIndicatorFormula(
                        formula, indkey,
                        valuesByIndkey.getOrDefault(indkey, List.of()));
                if (err == null) {
                    //包内有完整指标定义：再补指标库公式跨指标引用的值型（存在性仍由原闭包规则负责）
                    err = PerfFormulaUtils.checkCrossScoreValueTypes(indkey, formula, valuesByIndkey);
                }
                if (err != null) {
                    add(issues, PerfPackageErrorCode.PKG_FORMULA_INVALID,
                            "指标「" + indkey + "」得分公式:" + err);
                }
            } catch (RuntimeException ex) {
                add(issues, PerfPackageErrorCode.PKG_FORMULA_INVALID,
                        "指标「" + indkey + "」得分公式校验异常:" + ex.getMessage());
            }
        }

        //—— B. 挂接覆盖公式（逐组：先装完整上下文，再做跨指标值槽闭合 + 依赖环，
        //      两遍遍历避免同组挂接数组顺序导致后位兄弟指标被误判不存在） ——
        for (Map<String, Object> g : groups) {
            String grpkey = str(g, "grpkey");
            if (isBlank(grpkey)) {
                continue;
            }
            Map<String, List<PerfIvalue>> groupCtxValues = new LinkedHashMap<>();
            List<PerfFormulaUtils.GitemFormula> views = new ArrayList<>();
            for (Map<String, Object> gi : gitemsByGroup.getOrDefault(grpkey, List.of())) {
                String indkey = str(gi, "indkey");
                if (isBlank(indkey) || !indicatorByKey.containsKey(indkey)) {
                    continue;//悬空挂接他处已报
                }
                groupCtxValues.put(indkey, valuesByIndkey.getOrDefault(indkey, List.of()));
                String override = str(gi, "scoreformula");
                String effective = !isBlank(override)
                        ? override : str(indicatorByKey.get(indkey), "scoreformula");
                views.add(new PerfFormulaUtils.GitemFormula(indkey, effective));
            }
            //第二遍：上下文已含同组全部挂接指标，逐条校实际生效公式（覆盖优先，否则指标库公式）
            for (Map<String, Object> gi : gitemsByGroup.getOrDefault(grpkey, List.of())) {
                String indkey = str(gi, "indkey");
                if (isBlank(indkey) || !indicatorByKey.containsKey(indkey)) {
                    continue;
                }
                String override = str(gi, "scoreformula");
                boolean hasOverride = !isBlank(override);
                String effective = hasOverride
                        ? override : str(indicatorByKey.get(indkey), "scoreformula");
                if (isBlank(effective)) {
                    continue;
                }
                String source = hasOverride ? "覆盖公式" : "指标库公式";
                try {
                    String err = hasOverride
                            ? PerfFormulaUtils.checkGitemFormula(indkey, effective, groupCtxValues)
                            : PerfFormulaUtils.checkGroupCrossScoreValueRefs(
                                    indkey, effective, groupCtxValues);
                    if (err != null) {
                        add(issues, PerfPackageErrorCode.PKG_FORMULA_INVALID,
                                "挂接「" + grpkey + "/" + indkey + "」" + source + ":" + err);
                    }
                } catch (RuntimeException ex) {
                    add(issues, PerfPackageErrorCode.PKG_FORMULA_INVALID,
                            "挂接「" + grpkey + "/" + indkey + "」" + source + "校验异常:" + ex.getMessage());
                }
            }
            try {
                PerfFormulaUtils.checkGitemCycle(views);
            } catch (RuntimeException ex) {
                add(issues, PerfPackageErrorCode.PKG_FORMULA_INVALID,
                        "分组「" + grpkey + "」指标公式:" + ex.getMessage());
            }
        }

        //—— C. 组公式（childaggr=formula 配对） ——
        for (Map<String, Object> g : groups) {
            String grpkey = str(g, "grpkey");
            if (isBlank(grpkey)) {
                continue;
            }
            String childaggr = isBlank(str(g, "childaggr")) ? "weighted_sum" : str(g, "childaggr");
            String formula = str(g, "formula");
            if (!"formula".equals(childaggr)) {
                if (!isBlank(formula)) {
                    add(issues, PerfPackageErrorCode.PKG_FORMULA_INVALID,
                            "分组「" + grpkey + "」配置了下级汇总公式，但下级汇总方式不是「公式」，公式不会生效");
                }
                continue;
            }
            if (isBlank(formula)) {
                add(issues, PerfPackageErrorCode.PKG_FORMULA_INVALID,
                        "分组「" + grpkey + "」下级汇总选了「公式」，公式表达式必填");
                continue;
            }
            PerfFormulaUtils.Scope scope = PerfGroupType.isShared(str(g, "grouptype"))
                    ? PerfFormulaUtils.Scope.ITEM : PerfFormulaUtils.Scope.CHILD;
            try {
                PerfFormulaUtils.checkFormula(formula, scope,
                        buildGroupFormulaCtx(g, scope, groupByKey, childrenByParent, gitemsByGroup,
                                unitsByGroup, indicatorByKey, valuesByIndkey, refProkeysByGroup, paramKeys));
            } catch (RuntimeException ex) {
                add(issues, PerfPackageErrorCode.PKG_FORMULA_INVALID,
                        "分组「" + grpkey + "」公式:" + ex.getMessage());
            }
        }

        //—— D. 单元票内公式 formulaItem（itemagg=formula 配对，ITEM 作用域） ——
        for (Map<String, Object> u : units) {
            String unitkey = str(u, "unitkey");
            String ownerGrpkey = str(u, "grpkey");
            if (isBlank(unitkey) || !groupByKey.containsKey(ownerGrpkey)) {
                continue;//空键/悬空组他处已报
            }
            String itemagg = isBlank(str(u, "itemagg")) ? "weighted_sum" : str(u, "itemagg");
            String formulaItem = str(u, "formulaItem");
            if (!"formula".equals(itemagg)) {
                if (!isBlank(formulaItem)) {
                    add(issues, PerfPackageErrorCode.PKG_FORMULA_INVALID,
                            "单元「" + unitkey + "」配置了指标汇总公式，但指标汇总方式不是「公式」，公式不会生效");
                }
                continue;
            }
            if (isBlank(formulaItem)) {
                add(issues, PerfPackageErrorCode.PKG_FORMULA_INVALID,
                        "单元「" + unitkey + "」指标汇总选了「公式」，公式表达式必填");
                continue;
            }
            try {
                PerfFormulaUtils.Ctx ctx = new PerfFormulaUtils.Ctx();
                ctx.paramKeys = paramKeys;
                ctx.valuesByIndKey.putAll(itemContextValues(
                        ownerGrpkey, gitemsByGroup, indicatorByKey, valuesByIndkey));
                PerfFormulaUtils.checkFormula(formulaItem, PerfFormulaUtils.Scope.ITEM, ctx);
            } catch (RuntimeException ex) {
                add(issues, PerfPackageErrorCode.PKG_FORMULA_INVALID,
                        "单元「" + unitkey + "」指标汇总公式:" + ex.getMessage());
            }
        }
    }

    /** 组公式上下文装配（与 PerfProjectValidator.buildFormulaCtx 同口径，按包内业务键组织） */
    private static PerfFormulaUtils.Ctx buildGroupFormulaCtx(
            Map<String, Object> selfGroup, PerfFormulaUtils.Scope scope,
            Map<String, Map<String, Object>> groupByKey,
            Map<String, List<Map<String, Object>>> childrenByParent,
            Map<String, List<Map<String, Object>>> gitemsByGroup,
            Map<String, List<Map<String, Object>>> unitsByGroup,
            Map<String, Map<String, Object>> indicatorByKey,
            Map<String, List<PerfIvalue>> valuesByIndkey,
            Map<String, List<String>> refProkeysByGroup,
            Set<String> paramKeys) {
        PerfFormulaUtils.Ctx ctx = new PerfFormulaUtils.Ctx();
        ctx.paramKeys = paramKeys;
        String selfGrpkey = str(selfGroup, "grpkey");
        PerfGroup self = new PerfGroup();
        self.setGrpkey(selfGrpkey);
        self.setGrouptype(str(selfGroup, "grouptype"));
        ctx.self = self;
        if ("3".equals(str(selfGroup, "grouptype"))) {
            //引用组：直接下级=refLines 被引项目伪节点（env 装配以 prokey 为键）
            for (String prokey : refProkeysByGroup.getOrDefault(selfGrpkey, List.of())) {
                PerfGroup pseudo = new PerfGroup();
                pseudo.setGrpkey(prokey);
                ctx.childByKey.put(prokey, pseudo);
            }
        } else {
            for (Map<String, Object> child : childrenByParent.getOrDefault(selfGrpkey, List.of())) {
                PerfGroup cg = new PerfGroup();
                cg.setGrpkey(str(child, "grpkey"));
                cg.setName(str(child, "name"));
                cg.setGrouptype(str(child, "grouptype"));
                ctx.childByKey.put(str(child, "grpkey"), cg);
            }
        }
        for (Map<String, Object> u : unitsByGroup.getOrDefault(selfGrpkey, List.of())) {
            PerfEunit eu = new PerfEunit();
            eu.setUnitkey(str(u, "unitkey"));
            ctx.unitByKey.put(str(u, "unitkey"), eu);
        }
        ctx.nonScorableChildNames.putAll(nonScorableChildren(
                selfGrpkey, groupByKey, childrenByParent, gitemsByGroup,
                indicatorByKey, valuesByIndkey));
        if (scope == PerfFormulaUtils.Scope.ITEM) {
            ctx.valuesByIndKey.putAll(itemContextValues(
                    selfGrpkey, gitemsByGroup, indicatorByKey, valuesByIndkey));
        }
        return ctx;
    }

    /** ITEM 作用域挂接指标值定义：本组挂接 indkey → 该指标值槽清单 */
    private static Map<String, List<PerfIvalue>> itemContextValues(
            String grpkey,
            Map<String, List<Map<String, Object>>> gitemsByGroup,
            Map<String, Map<String, Object>> indicatorByKey,
            Map<String, List<PerfIvalue>> valuesByIndkey) {
        Map<String, List<PerfIvalue>> out = new LinkedHashMap<>();
        for (Map<String, Object> gi : gitemsByGroup.getOrDefault(grpkey, List.of())) {
            String indkey = str(gi, "indkey");
            if (!isBlank(indkey) && indicatorByKey.containsKey(indkey)) {
                out.put(indkey, valuesByIndkey.getOrDefault(indkey, List.of()));
            }
        }
        return out;
    }

    /**
     * 纯收集子组探测（与 {@link PerfFormulaUtils#collectNonScorableChildren} 同语义）：
     * 直接孩子中（引用组 3 跳过），子树含环评组(2)却全树无计分挂接者，grpkey→组名。
     */
    private static Map<String, String> nonScorableChildren(
            String selfGrpkey,
            Map<String, Map<String, Object>> groupByKey,
            Map<String, List<Map<String, Object>>> childrenByParent,
            Map<String, List<Map<String, Object>>> gitemsByGroup,
            Map<String, Map<String, Object>> indicatorByKey,
            Map<String, List<PerfIvalue>> valuesByIndkey) {
        Map<String, String> nonScorable = new LinkedHashMap<>();
        for (Map<String, Object> child : childrenByParent.getOrDefault(selfGrpkey, List.of())) {
            String childKey = str(child, "grpkey");
            if ("3".equals(str(child, "grouptype"))) {
                continue;
            }
            if (subtreeContainsEvalGroup(childKey, groupByKey, childrenByParent)
                    && !subtreeHasScorable(childKey, groupByKey, childrenByParent,
                            gitemsByGroup, indicatorByKey, valuesByIndkey)) {
                nonScorable.put(childKey, str(child, "name"));
            }
        }
        return nonScorable;
    }

    /** 子树是否含环评组（grouptype=2；引用组 3 分支跳过） */
    private static boolean subtreeContainsEvalGroup(
            String grpkey, Map<String, Map<String, Object>> groupByKey,
            Map<String, List<Map<String, Object>>> childrenByParent) {
        Map<String, Object> node = groupByKey.get(grpkey);
        if (node == null) {
            return false;
        }
        if ("2".equals(str(node, "grouptype"))) {
            return true;
        }
        for (Map<String, Object> child : childrenByParent.getOrDefault(grpkey, List.of())) {
            if ("3".equals(str(child, "grouptype"))) {
                continue;
            }
            if (subtreeContainsEvalGroup(str(child, "grpkey"), groupByKey, childrenByParent)) {
                return true;
            }
        }
        return false;
    }

    /** 子树内是否存在可出分挂接（任一挂接指标含非佐证的数字/选项值槽；引用组 3 分支跳过） */
    private static boolean subtreeHasScorable(
            String grpkey, Map<String, Map<String, Object>> groupByKey,
            Map<String, List<Map<String, Object>>> childrenByParent,
            Map<String, List<Map<String, Object>>> gitemsByGroup,
            Map<String, Map<String, Object>> indicatorByKey,
            Map<String, List<PerfIvalue>> valuesByIndkey) {
        if (groupHasScorable(grpkey, gitemsByGroup, indicatorByKey, valuesByIndkey)) {
            return true;
        }
        for (Map<String, Object> child : childrenByParent.getOrDefault(grpkey, List.of())) {
            if ("3".equals(str(child, "grouptype"))) {
                continue;
            }
            if (subtreeHasScorable(str(child, "grpkey"), groupByKey, childrenByParent,
                    gitemsByGroup, indicatorByKey, valuesByIndkey)) {
                return true;
            }
        }
        return false;
    }

    /** 本组挂接中是否含计分（非佐证、数字 3/选项 11）值槽，口径同 GroupTreeEvaluator.hasScorableItem */
    private static boolean groupHasScorable(
            String grpkey,
            Map<String, List<Map<String, Object>>> gitemsByGroup,
            Map<String, Map<String, Object>> indicatorByKey,
            Map<String, List<PerfIvalue>> valuesByIndkey) {
        for (Map<String, Object> gi : gitemsByGroup.getOrDefault(grpkey, List.of())) {
            String indkey = str(gi, "indkey");
            if (!indicatorByKey.containsKey(indkey)) {
                continue;
            }
            for (PerfIvalue v : valuesByIndkey.getOrDefault(indkey, List.of())) {
                if (!"1".equals(v.getIsassist()) && PerfValueType.SCORABLE.contains(v.getValuetype())) {
                    return true;
                }
            }
        }
        return false;
    }

    /*--------------------------------- 通用小工具 ---------------------------------*/

    private static void validateLongKey(String key, String keyName, List<PerfPackageIssue> issues) {
        if (isBlank(key)) {
            return;
        }
        if (!PerfKeyValidUtils.isValidKeyFormat(key) || PerfKeyValidUtils.isReserved(key)) {
            add(issues, PerfPackageErrorCode.PKG_KEY_FORMAT_INVALID,
                    keyName + "「" + key
                            + "」不合规：须小写字母开头的小写字母/数字/下划线 2~64 位且不撞保留词");
        }
    }

    private static void add(List<PerfPackageIssue> issues, PerfPackageErrorCode code, String message) {
        issues.add(PerfPackageIssue.of(code, message));
    }

    private static JSONObject parseOrNull(String raw) {
        if (isBlank(raw) || NONE.equals(raw.trim())) {
            return null;
        }
        try {
            return JSON.parseObject(raw);
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object node) {
        return node instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> asMapList(Object node) {
        if (!(node instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map) {
                out.add((Map<String, Object>) item);
            }
        }
        return out;
    }

    private static String str(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
