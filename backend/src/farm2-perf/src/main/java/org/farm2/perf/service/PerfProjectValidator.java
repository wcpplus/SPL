package org.farm2.perf.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfRruleDao;
import org.farm2.base.event.EventDefinition;
import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfGroupType;
import org.farm2.perf.constant.PerfMissingPolicyEnum;
import org.farm2.perf.engine.score.TargetAttrs;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRrule;
import org.farm2.perf.dto.PerfValidateFinding;
import org.farm2.perf.dto.PerfValidateFinding.Loc;
import org.farm2.perf.dto.PerfValidateReport;
import org.farm2.perf.dto.extract.PerfExtractConfig;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.farm2.perf.utils.PerfExtractRules;
import org.farm2.perf.utils.PerfFormulaUtils;
import org.farm2.perf.utils.PerfGitemJsonUtils;
import org.farm2.perf.utils.PerfGradeUtils;
import org.farm2.perf.utils.PerfKeyValidUtils;
import org.farm2.perf.utils.PerfParamJsonUtils;
import org.farm2.perf.utils.PerfRruleUtils;
import org.farm2.perf.utils.PerfScopeJsonUtils;
import org.farm2.perf.utils.PerfValueType;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 发布前校验器（F6-1，详设 §十）：对整个考核项目做一次性全量静态体检，
 * 输出 E1~E12 错误 + W1~W10 提醒（W9 推后未实现；W5 已被保存期 E8 硬校覆盖；
 * W7 依赖 P4 评价期真人数据，P2 无法判定）。
 * <p>
 * 与保存期单点校验的差异：本组件<b>只收集不抛异常</b>，单条规则失败不影响其余规则；
 * JSON 损坏本身记为错误后扫描继续。保存期归一工具（PerfGitemJsonUtils/PerfEvalRefUtils/
 * PerfFormulaUtils/PerfParamJsonUtils/PerfGradeUtils）同源复用，禁止另立口径。
 * P2 期纯报告不阻断保存/复制；P4 周期启动时强制调用并按 error 拦截。
 *
 * @author farm2-perf
 */
@Component
public class PerfProjectValidator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    /** 四分类：1 聚合 / 2 环评 / 3 引用 / 4 共评（F7） */
    private static final Set<String> GROUP_TYPES = Set.of("1", "2", "3", "4");
    /** 共评组（4）允许人工通道 1~5 与 7 型数据提取（F7-S4）；6 型 360 角色组永久禁入 */
    private static final Set<String> SHARED_EVAL_TYPES = Set.of("1", "2", "3", "4", "5", "7");
    private static final Set<String> CHILD_AGGRS = Set.of("weighted_sum", "avg", "sum", "formula");
    /**
     * ITEMAGG（指标→票）枚举：与保存期 checkAggr 同集（weighted_sum/avg/sum/formula）。
     * 注意不是 UNITAGGR 那套（avg/median/trimmean/count_ratio）——sum 在票内合法
     * （指标分直接相加可为负，配合起始分扣减；P2-16），仅 weighted_sum 校验指标权重合计。
     */
    private static final Set<String> ITEM_AGGRS = Set.of("weighted_sum", "avg", "sum", "formula");
    private static final Set<String> INST_AGGRS = Set.of("avg", "sum", "last", "max", "min");
    private static final Set<String> MISSING_POLICIES = Set.of("skip", "zero", "block");

    @Autowired
    private PerfProjectDao perfProjectDao;
    @Autowired
    private PerfGroupDao perfGroupDao;
    @Autowired
    private PerfEunitDao perfEunitDao;
    @Autowired
    private PerfGitemDao perfGitemDao;
    @Autowired
    private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Autowired
    private PerfIndicatorDao perfIndicatorDao;
    @Autowired
    private PerfIvalueDao perfIvalueDao;
    @Autowired
    private PerfRruleDao perfRruleDao;
    @Autowired
    private org.farm2.perf.dao.PerfRaterGroupDao perfRaterGroupDao;
    @Autowired
    private PerfDataRegisterDao perfDataRegisterDao;
    @Autowired
    private PerfWindowDependencyValidator windowDependencyValidator;

    /** 收集桶：同 code+消息+定位自动去重 */
    private static class Bucket {
        final List<PerfValidateFinding> list = new ArrayList<>();
        final Set<String> seen = new HashSet<>();

        void add(String code, String message, Loc loc) {
            String key = code + "|" + StringUtils.defaultString(message) + "|"
                    + (loc == null ? "" : loc.getType() + ":" + loc.getId() + ":" + loc.getGroupId());
            if (seen.add(key)) {
                list.add(new PerfValidateFinding(code, message, loc));
            }
        }

        boolean isEmpty() {
            return list.isEmpty();
        }
    }

    /** 校验上下文：一次全量查询，规则间共享索引 */
    private class Ctx {
        PerfProject project;
        List<PerfGroup> groups;
        List<PerfEunit> units;
        List<PerfGroupRefproject> refs;
        List<PerfGitem> gitems;
        /** F7 结果运用规则（项目内全部） */
        List<PerfRrule> rules;
        final Map<String, PerfGroup> groupById = new HashMap<>();
        final Map<String, List<PerfGroup>> childrenByParent = new LinkedHashMap<>();
        final Map<String, List<PerfEunit>> unitsByGroup = new LinkedHashMap<>();
        final Map<String, List<PerfGitem>> gitemsByGroup = new LinkedHashMap<>();
        final Map<String, PerfGitem> gitemById = new HashMap<>();
        final Map<String, List<PerfGroupRefproject>> refsByGroup = new LinkedHashMap<>();
        final Map<String, PerfIndicator> indicatorById = new HashMap<>();
        final Map<String, List<PerfIvalue>> valuesByIndid = new HashMap<>();
        /** 360 评价人组（P4-F1：6 型单元引用勾稽） */
        final Map<String, org.farm2.perf.domain.PerfRaterGroup> raterGroupById = new HashMap<>();
        final Map<String, PerfProject> refProjectCache = new HashMap<>();
        /**环 BFS 跨项目出边记忆化（N4：同项目 findRefTargets 只查一次）*/
        final Map<String, List<String>> refTargetsCache = new HashMap<>();
        /** F6-4 注册行坐标缓存：indid|valuekey → 启用注册行（人/机构/公司可多行），懒加载 */
        final Map<String, List<PerfDataRegister>> registersByCoord = new HashMap<>();
        /** 全项目参数声明 key 集（损坏 PARAMJSON 跳过，其本身由 E12 记录） */
        final Set<String> paramKeys = new HashSet<>();
    }

    /**
     * 全量校验。
     *
     * @param projectId 项目 ID
     * @return 结构化报告（error/warning 列表按码+名称排序）
     */
    public PerfValidateReport validate(String projectId) {
        PerfProject project = perfProjectDao.findById(projectId);
        FarmExceptionUtils.throwNullEx(project, I18n.msg("考核项目不存在:?", projectId));
        if ("9".equals(project.getState())) {
            throw new RuntimeException(I18n.msg("考核项目不存在:?", projectId));
        }

        Ctx ctx = new Ctx();
        ctx.project = project;
        ctx.groups = perfGroupDao.findAllByProject(projectId);
        ctx.units = perfEunitDao.findAllByProject(projectId);
        ctx.refs = perfGroupRefprojectDao.findAllByProject(projectId);
        ctx.gitems = perfGitemDao.findAllByProject(projectId);
        ctx.rules = perfRruleDao.findByProject(projectId);
        for (org.farm2.perf.domain.PerfRaterGroup rg : perfRaterGroupDao.findByProject(projectId)) {
            ctx.raterGroupById.put(rg.getId(), rg);
        }

        for (PerfGroup g : ctx.groups) {
            ctx.groupById.put(g.getId(), g);
            ctx.childrenByParent.computeIfAbsent(g.getParentid(), k -> new ArrayList<>()).add(g);
            ctx.paramKeys.addAll(PerfParamJsonUtils.keys(g.getParamjson()));
        }
        for (PerfGroup g : ctx.groups) {
            ctx.childrenByParent
                    .computeIfAbsent(g.getId(), k -> new ArrayList<>())
                    .sort(Comparator.comparing(PerfGroup::getSortcode,
                            Comparator.nullsLast(Comparator.naturalOrder())));
        }
        for (PerfEunit u : ctx.units) {
            ctx.unitsByGroup.computeIfAbsent(u.getGroupid(), k -> new ArrayList<>()).add(u);
        }
        for (PerfGitem gi : ctx.gitems) {
            ctx.gitemsByGroup.computeIfAbsent(gi.getGroupid(), k -> new ArrayList<>()).add(gi);
            ctx.gitemById.put(gi.getId(), gi);
        }
        for (PerfGroupRefproject r : ctx.refs) {
            ctx.refsByGroup.computeIfAbsent(r.getGroupid(), k -> new ArrayList<>()).add(r);
        }
        List<String> indids = ctx.gitems.stream().map(PerfGitem::getIndid).distinct().toList();
        for (PerfIndicator ind : perfIndicatorDao.findByIds(indids)) {
            ctx.indicatorById.put(ind.getId(), ind);
        }
        for (PerfIvalue v : perfIvalueDao.findByIndids(indids)) {
            ctx.valuesByIndid.computeIfAbsent(v.getIndid(), k -> new ArrayList<>()).add(v);
        }

        Bucket errors = new Bucket();
        Bucket warnings = new Bucket();

        checkStructure(ctx, errors);
        checkKeys(ctx, errors);
        checkWeights(ctx, errors, warnings);
        checkFormulas(ctx, errors, warnings);
        checkGitemJson(ctx, errors);
        checkUnits(ctx, errors, warnings);
        checkExtractUnits(ctx, errors, warnings);
        checkRefProjects(ctx, errors);
        checkGrades(ctx, errors, warnings);
        checkParams(ctx, errors, warnings);
        checkPostscope(ctx, errors);
        checkIndicatorWarnings(ctx, warnings);

        return buildReport(errors, warnings);
    }

    /*--------------------------------- E1/E2 结构 ---------------------------------*/

    private void checkStructure(Ctx ctx, Bucket e) {
        //根组唯一（PARENTID=NONE 恰一个）
        List<PerfGroup> roots = ctx.childrenByParent.getOrDefault("NONE", List.of());
        if (roots.isEmpty()) {
            e.add("E2", "项目缺少根组（总分），结构已损坏，请重建项目", Loc.project(ctx.project.getId(), ctx.project.getName()));
        } else if (roots.size() > 1) {
            for (PerfGroup r : roots) {
                e.add("E2", "项目存在多个根组，根组必须唯一", Loc.group(r));
            }
        }
        for (PerfGroup g : ctx.groups) {
            boolean root = "NONE".equals(g.getParentid());
            if (!root && !ctx.groupById.containsKey(g.getParentid())) {
                e.add("E2", "父分组不存在（结构悬空）:" + StringUtils.defaultString(g.getParentid()), Loc.group(g));
            }
            String type = g.getGrouptype();
            List<PerfGroup> children = ctx.childrenByParent.getOrDefault(g.getId(), List.of());
            if (!GROUP_TYPES.contains(type)) {
                e.add("E2", "组类型非法（1聚合组 2环评组 3引用组 4共评组）:" + type, Loc.group(g));
            } else if (PerfGroupType.isEvalLike(type)) {
                //环评组（2）/共评组（4）均为评价类叶组：必为叶、≥1 单元、≥1 挂接
                if (!children.isEmpty()) {
                    e.add("E2", "环评组/共评组不能包含下级分组（评价类组必为叶）", Loc.group(g));
                }
                //E1：每评价类组≥1 单元≥1 挂接
                if (ctx.unitsByGroup.getOrDefault(g.getId(), List.of()).isEmpty()) {
                    e.add("E1", "环评组/共评组下至少配置 1 个评价人单元", Loc.group(g));
                }
                if (ctx.gitemsByGroup.getOrDefault(g.getId(), List.of()).isEmpty()) {
                    //2026-10-30 拍板：E1 不放宽纯问卷组——外部问卷的回收结果必须由指标承载，
                    //组内仅有 7 型（外部问卷）单元时文案指路推荐建模（共评组无 7 型，走普通文案）
                    List<PerfEunit> siblings = ctx.unitsByGroup.getOrDefault(g.getId(), List.of());
                    boolean questionnaireOnly = PerfGroupType.isEnv(type) && !siblings.isEmpty()
                            && siblings.stream().allMatch(u -> "7".equals(u.getEvaltype()));
                    e.add("E1", questionnaireOnly
                            ? "环评组下至少挂接 1 个指标：外部问卷的回收结果需由指标承载（如建一个「满意度得分」数字指标），"
                            + "问卷通道在考核运行期把分数写入该指标"
                            : "环评组/共评组下至少挂接 1 个指标", Loc.group(g));
                }
            } else if ("3".equals(type)) {
                //引用组必为叶
                if (!children.isEmpty()) {
                    e.add("E2", "引用组不能包含下级分组（引用组必为叶）", Loc.group(g));
                }
                if (ctx.refsByGroup.getOrDefault(g.getId(), List.of()).isEmpty()) {
                    e.add("E7b", "引用组至少添加 1 个引用项目", Loc.group(g));
                }
            } else if (children.isEmpty()) {
                //聚合组（含根组）必有下级分组——显式 E2，不依赖 weighted_sum 权重合计旁路
                //（根组 childaggr=avg/sum/formula 时合计校验不触发，M1 漏报修复）
                e.add("E2", root ? "根组（总分）下没有任何下级分组，请先搭评价结构"
                        : "聚合组下没有任何下级分组（如需引用其他项目结果并在本组内做公式变换，请改用引用组）",
                        Loc.group(g));
            }
        }
        //单元只在评价类叶组（环评 2 / 共评 4）
        for (PerfEunit u : ctx.units) {
            PerfGroup owner = ctx.groupById.get(u.getGroupid());
            if (owner == null || !PerfGroupType.isEvalLike(owner.getGrouptype())) {
                e.add("E2", "评价人单元只能挂在环评组/共评组下", Loc.unit(u, owner));
            }
        }
        //挂接只在评价类叶组（环评 2 / 共评 4）
        for (PerfGitem gi : ctx.gitems) {
            PerfGroup owner = ctx.groupById.get(gi.getGroupid());
            if (owner == null || !PerfGroupType.isEvalLike(owner.getGrouptype())) {
                e.add("E2", "挂接指标只能挂在环评组/共评组下", Loc.gitem(gi, ctx.indicatorById.get(gi.getIndid()), owner));
            }
        }
        //引用行只在引用组
        for (PerfGroupRefproject r : ctx.refs) {
            PerfGroup owner = ctx.groupById.get(r.getGroupid());
            if (owner == null || !"3".equals(owner.getGrouptype())) {
                e.add("E7b", "引用项目行只能挂在引用组下", Loc.ref(r, cachedProject(ctx, r.getRefprojectid()), owner));
            }
        }
    }

    /*--------------------------------- E3 key ---------------------------------*/

    private void checkKeys(Ctx ctx, Bucket e) {
        Map<String, PerfGroup> grpKeySeen = new HashMap<>();
        Map<String, PerfEunit> unitKeySeen = new HashMap<>();
        for (PerfGroup g : ctx.groups) {
            String key = g.getGrpkey();
            String msg = shortKeyError(key, "分组标识");
            if (msg != null) {
                e.add("E3", msg, Loc.group(g));
            } else {
                PerfGroup dup = grpKeySeen.put(key, g);
                if (dup != null) {
                    e.add("E3", "分组标识在本项目重复:" + key, Loc.group(g));
                }
                //GRPKEY/UNITKEY 同项目跨表互斥
                if (unitKeySeen.containsKey(key)) {
                    e.add("E3", "分组标识与评价人单元标识重名:" + key, Loc.group(g));
                }
            }
        }
        for (PerfEunit u : ctx.units) {
            String key = u.getUnitkey();
            String msg = shortKeyError(key, "单元标识");
            if (msg != null) {
                e.add("E3", msg, Loc.unit(u, ctx.groupById.get(u.getGroupid())));
            } else {
                PerfEunit dup = unitKeySeen.put(key, u);
                if (dup != null) {
                    e.add("E3", "单元标识在本项目重复:" + key,
                            Loc.unit(u, ctx.groupById.get(u.getGroupid())));
                }
                if (grpKeySeen.containsKey(key)) {
                    e.add("E3", "单元标识与本项目分组标识重名:" + key,
                            Loc.unit(u, ctx.groupById.get(u.getGroupid())));
                }
            }
        }
        //挂接指标 INDKEY/VALUEKEY 库级格式兜底（库级/指标内唯一性由指标库保存期保证）
        for (PerfGitem gi : ctx.gitems) {
            PerfIndicator ind = ctx.indicatorById.get(gi.getIndid());
            if (ind == null || !"1".equals(ind.getState())) {
                continue;//E11 已报
            }
            PerfGroup owner = ctx.groupById.get(gi.getGroupid());
            if (!PerfKeyValidUtils.isValidKeyFormat(ind.getIndkey())
                    || PerfKeyValidUtils.isReserved(ind.getIndkey())) {
                e.add("E3", "指标 key 非法或撞保留词:" + ind.getIndkey(), Loc.gitem(gi, ind, owner));
            }
            for (PerfIvalue v : ctx.valuesByIndid.getOrDefault(gi.getIndid(), List.of())) {
                if (!PerfKeyValidUtils.isValidKeyFormat(v.getValuekey())
                        || PerfKeyValidUtils.isReserved(v.getValuekey())) {
                    e.add("E3", "指标「" + ind.getName() + "」的值 key 非法或撞保留词:" + v.getValuekey(),
                            Loc.gitem(gi, ind, owner));
                }
            }
        }
    }

    /** 短码（GRPKEY/UNITKEY）格式+保留词校验，返回错误消息，合法返回 null */
    private String shortKeyError(String key, String label) {
        if (key == null || !key.matches("^[a-z][a-z0-9_]{1,15}$")) {
            return label + "须为小写字母开头的小写字母/数字/下划线(2~16位):" + key;
        }
        if (PerfKeyValidUtils.isReserved(key)) {
            return label + "撞保留词，请换一个:" + key;
        }
        return null;
    }

    /*--------------------------------- E4 权重 + W4 ---------------------------------*/

    private void checkWeights(Ctx ctx, Bucket e, Bucket w) {
        for (PerfGroup g : ctx.groups) {
            String type = g.getGrouptype();
            String childaggr = StringUtils.defaultIfBlank(g.getChildaggr(), "weighted_sum");
            //非法 childaggr 只跳过下级权重合计段，不跳过本组 ITEMAGG 扫描（L1：同组双故障都要报）
            if (!CHILD_AGGRS.contains(childaggr)) {
                e.add("E4", "下级汇总方式非法（按权重合计/取平均/累加/公式）:" + childaggr, Loc.group(g));
            } else if ("weighted_sum".equals(childaggr)) {
                if (PerfGroupType.isShared(type)) {
                    //共评组（4）无单元权重、无子组，下级权重合计不适用（WEIGHT 恒 NULL）；
                    //组内指标权重合计在本方法末段统一校验，此处显式跳过免落聚合组旁路
                    continue;
                }
                if ("2".equals(type)) {
                    List<PerfEunit> siblings = ctx.unitsByGroup.getOrDefault(g.getId(), List.of());
                    if (!siblings.isEmpty()) {//空单元组 E1 已报
                        BigDecimal sum = BigDecimal.ZERO;
                        for (PerfEunit u : siblings) {
                            if (u.getWeight() == null) {
                                w.add("W4", "评价人单元权重未配置，按 0 计", Loc.unit(u, g));
                            } else {
                                sum = sum.add(u.getWeight());
                            }
                        }
                        if (sum.compareTo(HUNDRED) != 0) {
                            e.add("E4", "评价人单元权重合计=" + sum.toPlainString() + "，须=100", Loc.group(g));
                        }
                    }
                } else if ("3".equals(type)) {
                    List<PerfGroupRefproject> rows = ctx.refsByGroup.getOrDefault(g.getId(), List.of());
                    if (!rows.isEmpty()) {//空引用组 E7b 已报
                        BigDecimal sum = BigDecimal.ZERO;
                        for (PerfGroupRefproject r : rows) {
                            if (r.getWeight() == null) {
                                w.add("W4", "引用项目权重未配置，按 0 计",
                                        Loc.ref(r, cachedProject(ctx, r.getRefprojectid()), g));
                            } else {
                                sum = sum.add(r.getWeight());
                            }
                        }
                        if (sum.compareTo(HUNDRED) != 0) {
                            e.add("E4", "引用项目权重合计=" + sum.toPlainString() + "，须=100", Loc.group(g));
                        }
                    }
                } else {
                    List<PerfGroup> children = ctx.childrenByParent.getOrDefault(g.getId(), List.of());
                    if (children.isEmpty()) {
                        continue;//空聚合组/根组结构问题 E2 已报，不再重复报 E4=0
                    }
                    BigDecimal sum = BigDecimal.ZERO;
                    for (PerfGroup child : children) {
                        if (child.getWeight() == null) {
                            w.add("W4", "下级分组权重未配置，按 0 计", Loc.group(child));
                        } else {
                            sum = sum.add(child.getWeight());
                        }
                    }
                    if (sum.compareTo(HUNDRED) != 0) {
                        e.add("E4", "下级分组权重合计=" + sum.toPlainString() + "，须=100", Loc.group(g));
                    }
                }
            }
        }
        //P4-F0：ITEMAGG/FORMULAITEM 下沉到评分单元——枚举校验（E4）与组内指标权重合计
        for (PerfEunit u : ctx.units) {
            PerfGroup g = ctx.groupById.get(u.getGroupid());
            try {
                PerfEvalRefUtils.checkUnitAggr(u.getUnitaggr());
            } catch (RuntimeException ex) {
                e.add("E4", ex.getMessage(), Loc.unit(u, g));
            }
            String itemagg = StringUtils.defaultIfBlank(u.getItemagg(), "weighted_sum");
            if (!ITEM_AGGRS.contains(itemagg)) {
                e.add("E4", "指标汇总方式非法（按权重合计/取平均/累加/公式）:" + itemagg,
                        Loc.unit(u, g));
            }
        }
        //组内指标权重合计=100：组内存在 weighted_sum 票内汇总的单元即校验（权重是挂接级共享配置）。
        //环评组（2）/共评组（4，单元 ITEMAGG 钉死 weighted_sum）同口径
        for (PerfGroup g : ctx.groups) {
            if (!PerfGroupType.isEvalLike(g.getGrouptype())) {
                continue;
            }
            List<PerfEunit> siblings = ctx.unitsByGroup.getOrDefault(g.getId(), List.of());
            boolean anyWeighted = siblings.stream()
                    .anyMatch(u -> "weighted_sum".equals(StringUtils.defaultIfBlank(u.getItemagg(), "weighted_sum")));
            if (!anyWeighted) {
                continue;
            }
            List<PerfGitem> items = ctx.gitemsByGroup.getOrDefault(g.getId(), List.of());
            if (items.isEmpty()) {
                continue;//空挂接 E1 已报
            }
            BigDecimal sum = BigDecimal.ZERO;
            for (PerfGitem gi : items) {
                if (gi.getWeight() == null) {
                    w.add("W4", "指标权重未配置，按 0 计",
                            Loc.gitem(gi, ctx.indicatorById.get(gi.getIndid()), g));
                } else {
                    sum = sum.add(gi.getWeight());
                }
            }
            if (sum.compareTo(HUNDRED) != 0) {
                e.add("E4", "组内指标权重合计=" + sum.toPlainString() + "，须=100", Loc.group(g));
            }
        }
    }

    /*--------------------------------- E5 公式 + W1 ---------------------------------*/

    private void checkFormulas(Ctx ctx, Bucket e, Bucket w) {
        for (PerfGroup g : ctx.groups) {
            String childaggr = StringUtils.defaultIfBlank(g.getChildaggr(), "weighted_sum");
            //FORMULA（第③步 下级汇总）；共评组（4）组公式直接引用指标项走 ITEM，其余组型走 CHILD
            if ("formula".equals(childaggr)) {
                if (StringUtils.isBlank(g.getFormula())) {
                    e.add("E5", "下级汇总选了「公式」，公式表达式必填", Loc.group(g));
                } else {
                    PerfFormulaUtils.Scope scope = PerfGroupType.isShared(g.getGrouptype())
                            ? PerfFormulaUtils.Scope.ITEM : PerfFormulaUtils.Scope.CHILD;
                    runGroupFormula(g, g.getFormula(), scope, ctx, e);
                }
            } else if (StringUtils.isNotBlank(g.getFormula())) {
                e.add("E5", "配置了下级汇总公式，但下级汇总方式不是「公式」，公式不会生效", Loc.group(g));
            }
        }
        //P4-F0：FORMULAITEM（第①步 指标→票）随 ITEMAGG 下沉到评分单元，逐单元校验；
        //ITEM 上下文仍按所属组的挂接指标装配（buildFormulaCtx 按组取 gitems）
        for (PerfEunit u : ctx.units) {
            String itemagg = StringUtils.defaultIfBlank(u.getItemagg(), "weighted_sum");
            boolean hasItemFormula = StringUtils.isNotBlank(u.getFormulaItem());
            if ("formula".equals(itemagg)) {
                if (!hasItemFormula) {
                    e.add("E5", "指标汇总选了「公式」，公式表达式必填",
                            Loc.unit(u, ctx.groupById.get(u.getGroupid())));
                } else {
                    PerfGroup owner = ctx.groupById.get(u.getGroupid());
                    if (owner != null) {
                        runGroupFormula(owner, u.getFormulaItem(), PerfFormulaUtils.Scope.ITEM, ctx, e);
                    }
                }
            } else if (hasItemFormula) {
                e.add("E5", "单元「" + u.getName()
                        + "」配置了指标汇总公式，但指标汇总方式不是「公式」，公式不会生效",
                        Loc.unit(u, ctx.groupById.get(u.getGroupid())));
            }
        }
        //指标级 SCOREFORMULA 兜底重扫（P1 保存期已拦）+ W1 数字值未引用
        for (PerfGitem gi : ctx.gitems) {
            PerfIndicator ind = ctx.indicatorById.get(gi.getIndid());
            PerfGroup owner = ctx.groupById.get(gi.getGroupid());
            if (ind == null || !"1".equals(ind.getState())) {
                continue;
            }
            List<PerfIvalue> values = ctx.valuesByIndid.getOrDefault(gi.getIndid(), List.of());
            try {
                String indError = PerfFormulaUtils.checkIndicatorFormula(
                        ind.getScoreformula(), ind.getIndkey(), values);
                if (indError != null) {
                    e.add("E5", "指标「" + ind.getName() + "」得分公式:" + indError, Loc.gitem(gi, ind, owner));
                }
            } catch (RuntimeException ex) {
                //与其余保存期工具调用同档防御：单规则异常不外溢（类纪律：坏数据不炸整个校验）
                e.add("E5", "指标「" + ind.getName() + "」得分公式校验异常:" + ex.getMessage(),
                        Loc.gitem(gi, ind, owner));
            }
            //W1（R27 修订）：按**生效公式**（挂接覆盖 R13 > 指标库）判引用；佐证值（ISASSIST=1）不参与得分
            //属预期配置，跳过不报。词边界匹配（N2）：ab/abc 互为前缀时纯 contains 会让 ab 免报；值 key
            //在五段式坐标中出现，后随 } 或 .attr（点不算键字符），故前瞻只挡 [a-z0-9_]
            String effective = StringUtils.isNotBlank(gi.getScoreformula())
                    ? gi.getScoreformula() : ind.getScoreformula();
            if (StringUtils.isNotBlank(effective)) {
                List<String> usedNames = new ArrayList<>();
                for (PerfIvalue v : values) {
                    if (PerfValueType.isNumber(v.getValuetype())
                            && formulaMentionsKey(effective, v.getValuekey())) {
                        usedNames.add(v.getName());
                    }
                }
                String source = StringUtils.isNotBlank(gi.getScoreformula()) ? "挂接覆盖公式" : "指标库公式";
                for (PerfIvalue v : values) {
                    if (!PerfValueType.isNumber(v.getValuetype())
                            || "1".equals(v.getIsassist())
                            || formulaMentionsKey(effective, v.getValuekey())) {
                        continue;
                    }
                    w.add("W1", "数字值「" + v.getName() + "」未出现在本项生效得分公式中（" + source
                            + (usedNames.isEmpty() ? "" : "，引用值：" + String.join("、", usedNames))
                            + "），填了不参与得分；仅留痕可在指标值定义标记「佐证值」消除本提醒",
                            Loc.gitem(gi, ind, owner));
                }
            }
        }
        //F7-S2 加固：挂接覆盖公式（五段式）组内存在性 + 依赖环。历史上覆盖公式只做本指标校验，
        //跨指标坏坐标/多节点环漏到引擎才静默 null 分；此处按组补扫，存量坏配置发布即进 E5 错误清单
        for (Map.Entry<String, List<PerfGitem>> entry : ctx.gitemsByGroup.entrySet()) {
            String groupId = entry.getKey();
            PerfGroup owner = ctx.groupById.get(groupId);
            List<PerfGitem> gis = entry.getValue();
            Map<String, List<PerfIvalue>> valuesByIndkey = new LinkedHashMap<>();
            List<PerfFormulaUtils.GitemFormula> views = new ArrayList<>();
            for (PerfGitem gi : gis) {
                PerfIndicator ind = ctx.indicatorById.get(gi.getIndid());
                if (ind == null) {
                    continue;
                }
                valuesByIndkey.put(ind.getIndkey(),
                        ctx.valuesByIndid.getOrDefault(gi.getIndid(), List.of()));
                String effective = StringUtils.isNotBlank(gi.getScoreformula())
                        ? gi.getScoreformula() : ind.getScoreformula();
                views.add(new PerfFormulaUtils.GitemFormula(ind.getIndkey(), effective));
            }
            //对实际生效公式做组内全量存在性/类型校验：覆盖非空用覆盖，否则用指标库公式。
            //不能只校覆盖：库公式跨指标手敲的不存在指标/值槽同样会在运行期变成缺数 null。
            for (PerfGitem gi : gis) {
                PerfIndicator ind = ctx.indicatorById.get(gi.getIndid());
                if (ind == null) {
                    continue;
                }
                boolean override = StringUtils.isNotBlank(gi.getScoreformula());
                String effective = override ? gi.getScoreformula() : ind.getScoreformula();
                if (StringUtils.isBlank(effective)) {
                    continue;
                }
                try {
                    String gitemErr = override
                            ? PerfFormulaUtils.checkGitemFormula(
                                    ind.getIndkey(), effective, valuesByIndkey)
                            : PerfFormulaUtils.checkGroupCrossScoreValueRefs(
                                    ind.getIndkey(), effective, valuesByIndkey);
                    if (gitemErr != null) {
                        e.add("E5", (override ? "挂接覆盖公式:" : "指标库公式:") + gitemErr,
                                Loc.gitem(gi, ind, owner));
                    }
                } catch (RuntimeException ex) {
                    e.add("E5", (override ? "挂接覆盖公式" : "指标库公式")
                            + "校验异常:" + ex.getMessage(), Loc.gitem(gi, ind, owner));
                }
            }
            //环检测（生效公式，覆盖优先、否则指标库回退；只拦跨指标多节点环 A→B→A，
            //本指标值槽自引是 R23 合法形态，建图时跳过，值槽存在性另由 checkIndicatorFormula 校）
            try {
                PerfFormulaUtils.checkGitemCycle(views);
            } catch (RuntimeException ex) {
                e.add("E5", ex.getMessage(), Loc.group(owner));
            }

            //E5 目标值覆盖：生效公式引用 .targetval/.baseval/.stretchval 时，被引指标挂接的
            //TARGETJSON 必须配齐对应档位，否则引擎期公式取数失败静默 null→整票被判 NO_VOTE
            //（2026-12 真机全员“无有效样本”根因：得分公式引 targetval，而三级目标值全空）
            //同组 indkey（小写）→ 目标值 JSON / 指标中文名 / 指标定义 ID，文案把技术 key 转业务名
            Map<String, String> targetJsonByIndkey = new LinkedHashMap<>();
            Map<String, String> indNameByKey = new LinkedHashMap<>();
            Map<String, String> indidByKey = new LinkedHashMap<>();
            for (PerfGitem gi : gis) {
                PerfIndicator pi = ctx.indicatorById.get(gi.getIndid());
                if (pi != null) {
                    String key = pi.getIndkey().toLowerCase();
                    targetJsonByIndkey.put(key, gi.getTargetjson());
                    indNameByKey.put(key, pi.getName());
                    indidByKey.put(key, pi.getId());
                }
            }
            for (PerfGitem gi : gis) {
                PerfIndicator ind = ctx.indicatorById.get(gi.getIndid());
                if (ind == null) {
                    continue;
                }
                String effective = StringUtils.isNotBlank(gi.getScoreformula())
                        ? gi.getScoreformula() : ind.getScoreformula();
                for (PerfFormulaUtils.TargetAttrRef ref
                        : PerfFormulaUtils.extractTargetAttrRefs(effective)) {
                    String refKey = ref.indkey().toLowerCase();
                    Map<String, Map<String, BigDecimal>> attrs =
                            TargetAttrs.parse(targetJsonByIndkey.get(refKey));
                    Map<String, BigDecimal> slotAttrs = attrs.get(ref.valuekey());
                    if (slotAttrs == null || !slotAttrs.containsKey(ref.attr())) {
                        //文案统一显业务中文名（指标名/值槽名），查不到才降级技术 key，避免给用户看 zzdz/value
                        String refIndName = indNameByKey.getOrDefault(refKey, ref.indkey());
                        String refValueName = resolveValueName(ctx, indidByKey.get(refKey), ref.valuekey());
                        e.add("E5", "指标「" + ind.getName() + "」的得分公式引用了指标「" + refIndName
                                + "」值槽「" + refValueName + "」的" + targetAttrLabel(ref.attr())
                                + "，但该挂接未配置对应三级目标值，请先补齐（否则算分因缺目标值失败、整项无有效样本）",
                                Loc.gitem(gi, ind, owner));
                    }
                }
            }
        }
    }

    /** 被引值槽技术 valuekey → 中文名（按指标定义鲜活比对；查不到降级原值，保证文案不空洞） */
    private String resolveValueName(PerfProjectValidator.Ctx ctx, String indid, String valuekey) {
        if (indid == null) {
            return valuekey;
        }
        List<PerfIvalue> vals = ctx.valuesByIndid.get(indid);
        if (vals == null) {
            return valuekey;
        }
        return vals.stream()
                .filter(v -> valuekey.equalsIgnoreCase(v.getValuekey()))
                .map(PerfIvalue::getName)
                .findFirst()
                .orElse(valuekey);
    }

    /** 三级目标值属性→中文名（校验文案用） */
    private static String targetAttrLabel(String attr) {
        return switch (attr) {
            case "targetval" -> "目标值";
            case "baseval" -> "基准值";
            case "stretchval" -> "挑战值";
            default -> attr;
        };
    }

    private void runGroupFormula(PerfGroup g, String formula, PerfFormulaUtils.Scope scope,
                                 Ctx ctx, Bucket e) {
        try {
            PerfFormulaUtils.checkFormula(formula, scope, buildFormulaCtx(g, scope, ctx));
        } catch (RuntimeException ex) {
            e.add("E5", ex.getMessage(), Loc.group(g));
        }
    }

    /** 内存版公式上下文（与 PerfGroupServiceImpl.buildFormulaCtx 同装配口径，不查库） */
    private PerfFormulaUtils.Ctx buildFormulaCtx(PerfGroup self, PerfFormulaUtils.Scope scope, Ctx ctx) {
        PerfFormulaUtils.Ctx fc = new PerfFormulaUtils.Ctx();
        fc.self = self;
        fc.paramKeys = ctx.paramKeys;
        if ("3".equals(self.getGrouptype())) {
            for (PerfGroupRefproject r : ctx.refsByGroup.getOrDefault(self.getId(), List.of())) {
                PerfProject refProject = cachedProject(ctx, r.getRefprojectid());
                if (refProject != null) {
                    PerfGroup pseudo = new PerfGroup();
                    pseudo.setId(r.getId());
                    pseudo.setGrpkey(refProject.getProkey());
                    pseudo.setName(refProject.getName());
                    fc.childByKey.put(refProject.getProkey(), pseudo);
                }
            }
        } else {
            for (PerfGroup child : ctx.childrenByParent.getOrDefault(self.getId(), List.of())) {
                fc.childByKey.put(child.getGrpkey(), child);
            }
        }
        for (PerfEunit u : ctx.unitsByGroup.getOrDefault(self.getId(), List.of())) {
            fc.unitByKey.put(u.getUnitkey(), u);
        }
        //纯收集子组（结构上永不出分）：CHILD 公式引用即 E5 硬拦（与单组保存闸同口径）
        fc.nonScorableChildNames.putAll(PerfFormulaUtils.collectNonScorableChildren(
                self, ctx.groups,
                gid -> PerfFormulaUtils.hasScorableItem(gid, ctx.gitemsByGroup, ctx.valuesByIndid)));
        if (scope == PerfFormulaUtils.Scope.ITEM) {
            for (PerfGitem gi : ctx.gitemsByGroup.getOrDefault(self.getId(), List.of())) {
                PerfIndicator ind = ctx.indicatorById.get(gi.getIndid());
                if (ind != null) {
                    fc.valuesByIndKey.put(ind.getIndkey(),
                            ctx.valuesByIndid.getOrDefault(gi.getIndid(), List.of()));
                }
            }
        }
        return fc;
    }

    /*--------------------------------- E6/E9/E11 挂接 ---------------------------------*/

    private void checkGitemJson(Ctx ctx, Bucket e) {
        for (PerfGitem gi : ctx.gitems) {
            PerfGroup owner = ctx.groupById.get(gi.getGroupid());
            //F7 共评组（4）：动态行 expr 模板禁用 {echo.*}（N19 不做来源回显）；保存期已硬拦，发布闸复扫兜底
            if (owner != null && PerfGroupType.isShared(owner.getGrouptype())
                    && StringUtils.isNotBlank(gi.getAggrfunc()) && gi.getAggrfunc().contains("{echo.")) {
                e.add("E5", "共评组不支持来源回显，动态行自定义公式不能含 {echo.*} 变量，请改用 {row.*}/{rows.*}",
                        Loc.gitem(gi, ctx.indicatorById.get(gi.getIndid()), owner));
            }
            PerfIndicator ind = ctx.indicatorById.get(gi.getIndid());
            //E11：挂接指标必须存在且启用
            if (ind == null || "9".equals(ind.getState())) {
                e.add("E11", "挂接的指标不存在（可能已被删除），请移除挂接", Loc.gitem(gi, null, owner));
                continue;
            }
            if (!"1".equals(ind.getState())) {
                e.add("E11", "挂接的指标「" + ind.getName() + "」已停用，请更换或移除", Loc.gitem(gi, ind, owner));
                //停用/删除指标的配置细项不再细扫（值定义可能正在编辑，易刷过期噪音）；结构类规则在他处照常
                continue;
            }
            List<PerfIvalue> values = ctx.valuesByIndid.getOrDefault(gi.getIndid(), List.of());
            //E6 三级目标值
            if (StringUtils.isNotBlank(gi.getTargetjson())) {
                try {
                    PerfGitemJsonUtils.normalizeTargetjson(gi.getTargetjson(), values);
                } catch (RuntimeException ex) {
                    e.add("E6", ex.getMessage(), Loc.gitem(gi, ind, owner));
                }
            }
            //E5 动态行行模板引用三级目标值 → 本挂接 TARGETJSON 必须配齐对应档位
            //（与得分公式目标值校验同性质；行方言只引本指标值槽，缺配引擎期动态行算分静默失败）
            Map<String, Map<String, BigDecimal>> rowAttrs = TargetAttrs.parse(gi.getTargetjson());
            for (PerfGitemJsonUtils.RowTargetRef ref
                    : PerfGitemJsonUtils.extractRowTargetRefs(gi.getAggrfunc())) {
                Map<String, BigDecimal> slotAttrs = rowAttrs.get(ref.valuekey());
                if (slotAttrs == null || !slotAttrs.containsKey(ref.attr())) {
                    String valueName = resolveValueName(ctx, gi.getIndid(), ref.valuekey());
                    e.add("E5", "指标「" + ind.getName() + "」的动态行公式引用了值槽「" + valueName
                            + "」的" + targetAttrLabel(ref.attr())
                            + "，但该挂接未配置对应三级目标值，请先补齐（否则动态行算分因缺目标值失败）",
                            Loc.gitem(gi, ind, owner));
                }
            }
            //E6 档分覆盖（恒空=用指标默认档分，合法）
            if (StringUtils.isNotBlank(gi.getMapjson())) {
                try {
                    PerfGitemJsonUtils.normalizeMapjson(gi.getMapjson(), values);
                } catch (RuntimeException ex) {
                    e.add("E6", ex.getMessage(), Loc.gitem(gi, ind, owner));
                }
            }
            //E9 跨级加减分
            if ("1".equals(gi.getVeto())) {
                try {
                    PerfGitemJsonUtils.checkVeto("1", gi.getVetojson(), values, scopeChain(gi.getGroupid(), ctx));
                } catch (RuntimeException ex) {
                    e.add("E9", ex.getMessage(), Loc.gitem(gi, ind, owner));
                }
            }
        }
    }

    /** 挂接所在组→根组祖先链（内存上溯，guard 50 层防环；同 PerfGitemServiceImpl.buildScopeChain） */
    private List<PerfGroup> scopeChain(String groupId, Ctx ctx) {
        List<PerfGroup> chain = new ArrayList<>();
        Set<String> guard = new HashSet<>();
        PerfGroup cur = ctx.groupById.get(groupId);
        while (cur != null && cur.getId() != null && guard.add(cur.getId()) && guard.size() <= 50) {
            chain.add(cur);
            if ("NONE".equals(cur.getParentid())) {
                break;
            }
            cur = ctx.groupById.get(cur.getParentid());
        }
        return chain;
    }

    /*--------------------------------- E7 单元 ---------------------------------*/

    private void checkUnits(Ctx ctx, Bucket e, Bucket w) {
        for (PerfEunit u : ctx.units) {
            PerfGroup owner = ctx.groupById.get(u.getGroupid());
            if (owner == null || !PerfGroupType.isEvalLike(owner.getGrouptype())) {
                continue;//E2 已报
            }
            //L3：位次缺失属结构损坏（正常数据 NOT NULL），单列 E7 而非让前排比较静默跳过
            if (u.getSortcode() == null) {
                e.add("E7", "单元「" + u.getName() + "」位次数据异常（SORTCODE 缺失），请重排单元顺序",
                        Loc.unit(u, owner));
            }
            String type = u.getEvaltype();
            String evalref = null;
            if (!Set.of("1", "2", "3", "4", "5", "6", "7").contains(type)) {
                e.add("E7", "评价人类型非法（1~7）:" + type, Loc.unit(u, owner));
            } else {
                //共评组（4）：人工 1~5 + 7 型数据提取（F7-S4）；6 型 360 角色组永久禁入（保存期已硬拦，此为发布闸复扫）
                if (PerfGroupType.isShared(owner.getGrouptype()) && !SHARED_EVAL_TYPES.contains(type)) {
                    e.add("E7", "共评组不支持 360评价组(6) 通道，仅支持人工通道（1~5）与数据提取(7）:" + type,
                            Loc.unit(u, owner));
                }
                try {
                    evalref = PerfEvalRefUtils.normalize(u.getEvalref(), type);
                } catch (RuntimeException ex) {
                    e.add("E7", ex.getMessage(), Loc.unit(u, owner));
                }
                try {
                    PerfEvalRefUtils.checkFailsafe(u.getFailsafe(), type);
                } catch (RuntimeException ex) {
                    e.add("E7", ex.getMessage(), Loc.unit(u, owner));
                }
                try {
                    PerfEvalRefUtils.checkAnonymous(u.getAnonymous(), type);
                } catch (RuntimeException ex) {
                    e.add("E7", ex.getMessage(), Loc.unit(u, owner));
                }
                if (evalref != null && "6".equals(type)) {
                    //P4-F1：6 型引用的 360 组必须在同项目有效（人数上下限勾稽在组保存链保证）
                    String rgid = PerfEvalRefUtils.raterGroupIdOf(evalref);
                    if (rgid == null || !ctx.raterGroupById.containsKey(rgid)) {
                        e.add("E7", "单元引用的360评价人组不存在或不属于本项目，请重新选择", Loc.unit(u, owner));
                    }
                }
            }
            //SHOWUNITS：同组存在+位次在前
            if (StringUtils.isNotBlank(u.getShowunits())) {
                List<String> keys;
                try {
                    keys = JSON.parseArray(u.getShowunits(), String.class);
                } catch (RuntimeException ex) {
                    e.add("E7", "只读回显不是合法 JSON 数组", Loc.unit(u, owner));
                    keys = List.of();
                }
                Map<String, PerfEunit> siblings = new HashMap<>();
                for (PerfEunit s : ctx.unitsByGroup.getOrDefault(u.getGroupid(), List.of())) {
                    siblings.put(s.getUnitkey(), s);
                }
                for (String k : keys) {
                    PerfEunit target = siblings.get(k);
                    if (target == null) {
                        e.add("E7", "只读回显引用的单元「" + k + "」不在本评价组（可能已删除）", Loc.unit(u, owner));
                    } else if (u.getSortcode() == null || target.getSortcode() == null) {
                        e.add("E7", "单元位次数据异常（SORTCODE 缺失），无法判定只读回显「" + k + "」的前后排关系",
                                Loc.unit(u, owner));
                    } else if (target.getSortcode() >= u.getSortcode()) {
                        e.add("E7", "只读回显只允许引用排在本单元前面的单元「" + k + "」", Loc.unit(u, owner));
                    }
                }
            }
            checkRatable(u, owner, ctx, e);
            //W10：count_ratio 需要组满分可推导
            if (StringUtils.isNotBlank(u.getUnitaggr()) && owner.getMaxscore() == null) {
                try {
                    JSONObject aggr = JSON.parseObject(u.getUnitaggr());
                    if (aggr != null && "count_ratio".equals(aggr.getString("fn"))) {
                        w.add("W10", "单元内聚合为达标率计票，但所属评价组未设上限分，组满分不可推导，"
                                + "P4 无法计算得分率", Loc.unit(u, owner));
                    }
                } catch (RuntimeException ignored) {
                    //非法 JSON 已在 E4 checkUnitAggr 记录
                }
            }
        }
        //F2c（D-25 修订）：评价窗口下沉到评价人单元，形状/E1 单元边/E2 组边/环检测统一走共享校验件。
        //形状非法=ERROR 进 E7 硬拦（启动闸 error=0）；时序冲突 W14/循环依赖 W15=WARNING 不拦存、不拦启动。
        //F2c-2 起组级 WINDJSON 列已删除，窗口配置唯一存储=perf_eunit.WINDJSON
        for (PerfWindowDependencyValidator.Issue issue : windowDependencyValidator.validate(ctx.groups, ctx.units)) {
            Loc loc = null;
            if (issue.unitId() != null) {
                PerfEunit hit = null;
                for (PerfEunit u : ctx.units) {
                    if (issue.unitId().equals(u.getId())) {
                        hit = u;
                        break;
                    }
                }
                if (hit != null) {
                    loc = Loc.unit(hit, ctx.groupById.get(hit.getGroupid()));
                }
            } else if (issue.groupId() != null) {
                PerfGroup g = ctx.groupById.get(issue.groupId());
                if (g != null) {
                    loc = Loc.group(g);
                }
            }
            if (issue.severity() == PerfWindowDependencyValidator.Severity.ERROR) {
                e.add(issue.code(), issue.message(), loc);
            } else {
                w.add(issue.code(), issue.message(), loc);
            }
        }
    }

    /** RATABLEJSON 失效勾选/单元整体至少一个可填值（P2-17/26，保存期同源口径；
     *  2026-11-03 起回显统一由单元级 SHOWUNITS 表达，echo 键废弃并忽略） */
    private void checkRatable(PerfEunit u, PerfGroup owner, Ctx ctx, Bucket e) {
        if (StringUtils.isBlank(u.getRatablejson())) {
            return;
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(u.getRatablejson());
        } catch (RuntimeException ex) {
            e.add("E7", "指标填写模式不是合法 JSON 对象", Loc.unit(u, owner));
            return;
        }
        if (obj == null || obj.isEmpty()) {
            return;
        }
        List<PerfGitem> liveItems = ctx.gitemsByGroup.getOrDefault(u.getGroupid(), List.of());
        Set<String> covered = new HashSet<>();
        Set<String> fillableValues = new HashSet<>();
        for (String gitemId : obj.keySet()) {
            covered.add(gitemId);
            PerfGitem gi = ctx.gitemById.get(gitemId);
            if (gi == null || !liveItems.contains(gi)) {
                e.add("E7", "指标填写模式包含已不存在的挂接指标行「" + gitemId + "」，请删除失效行（红行）",
                        Loc.unit(u, owner));
                continue;
            }
            Object rawEntry = obj.get(gitemId);
            if (!(rawEntry instanceof Map)) {
                e.add("E7", "指标填写模式格式不合法（应为 {values:[...]}）", Loc.unit(u, owner));
                continue;
            }
            JSONObject entry = obj.getJSONObject(gitemId);
            Set<String> liveValueKeys = new HashSet<>();
            for (PerfIvalue v : ctx.valuesByIndid.getOrDefault(gi.getIndid(), List.of())) {
                liveValueKeys.add(v.getValuekey());
            }
            List<?> rawValues = entry.get("values") instanceof List ? entry.getJSONArray("values") : List.of();
            for (Object v : rawValues) {
                String vkey = v == null ? null : v.toString();
                if (vkey != null) {
                    if (!liveValueKeys.contains(vkey)) {
                        PerfIndicator ind = ctx.indicatorById.get(gi.getIndid());
                        e.add("E7", "可填值「" + vkey + "」已不在指标「"
                                + (ind == null ? gi.getIndid() : ind.getName()) + "」的值定义中，请删除失效勾选（红行）",
                                Loc.unit(u, owner));
                    } else {
                        fillableValues.add(vkey);
                    }
                }
            }
        }
        //单元整体至少一个可填值：未在 RATABLE 中出现的挂接缺省=全值可评；
        //全部挂接都被覆盖时，至少有一个被勾选的可填值
        boolean hasDefaultFillable = liveItems.stream().anyMatch(gi -> !covered.contains(gi.getId()));
        if (!liveItems.isEmpty() && !hasDefaultFillable && fillableValues.isEmpty()) {
            e.add("E7", "本单元没有任何可填写的值（全部指标均为纯回显），至少保留一个可填值", Loc.unit(u, owner));
        }
    }

    /*--------------------------------- E7 F6-4 数据提取单元 ---------------------------------*/

    /**
     * F6-4 7 型提取单元专项校验（保存期同源规则的收集版，单条失败不影响其余规则）：
     * 配置可解析、挂接/值存在且可入池、启用注册行存在、聚合与快照相容、defval 同型。
     * F6-5（2026-11-18 拍板）：D-12 同组唯一归属已放开——同指标允许人工/提取多单元共评，
     * 各单元各出各票、按单元权重合并，故不再做 7 型互斥与人工可评宇宙剔除校验。
     */
    private void checkExtractUnits(Ctx ctx, Bucket e, Bucket w) {
        for (PerfGroup g : ctx.groups) {
            //F7-S4：扫描范围由环评组(2)扩到评价类叶组 EVAL_LIKE(2+4)
            if (!PerfGroupType.EVAL_LIKE.contains(g.getGrouptype())) {
                continue;
            }
            boolean shared = PerfGroupType.isShared(g.getGrouptype());
            List<PerfEunit> siblings = ctx.unitsByGroup.getOrDefault(g.getId(), List.of());
            //坐标 gitemId|valuekey → 接管的 7 型单元名（同槽重复接管 W16 用）
            Map<String, List<String>> coordOwners = new LinkedHashMap<>();
            for (PerfEunit u : siblings) {
                if (!"7".equals(u.getEvaltype())) {
                    continue;
                }
                if (StringUtils.isNotBlank(u.getRatablejson())) {
                    e.add("E7", "数据提取单元不应配置人工填写宇宙（RATABLEJSON 须为空）", Loc.unit(u, g));
                }
                PerfExtractConfig config;
                try {
                    config = PerfEvalRefUtils.parseExtract(u.getEvalref());
                } catch (RuntimeException ex) {
                    //坏形状已在 checkUnits 的 normalize 复扫记 E7，此处不重复报
                    continue;
                }
                for (String gitemId : config.gitemIds()) {
                    PerfGitem gi = ctx.gitemById.get(gitemId);
                    if (gi == null || !g.getId().equals(gi.getGroupid())) {
                        e.add("E7", "单元「" + u.getName() + "」数据提取包含不属于本评价组的挂接指标「"
                                + gitemId + "」", Loc.unit(u, g));
                        continue;
                    }
                    if (shared && "1".equals(gi.getDynamicadd())) {
                        e.add("E7", "共评组数据提取暂不支持动态指标（指标ID「" + gi.getIndid()
                                + "」），请取消接管（动态行系统取数后续版本支持）", Loc.unit(u, g));
                    }
                    checkExtractItem(u, gi, config, ctx, e, g, shared);
                    for (String vk : config.valuesOf(gitemId).keySet()) {
                        coordOwners.computeIfAbsent(gitemId + "|" + vk, k -> new ArrayList<>()).add(u.getName());
                    }
                }
            }
            //W16：同组多个 7 型单元重复接管同一值槽（运行时按单元 SORTCODE 后者覆盖前者，不硬拦）
            List<PerfEunit> extractUnits = siblings.stream()
                    .filter(u -> "7".equals(u.getEvaltype())).toList();
            for (Map.Entry<String, List<String>> en : coordOwners.entrySet()) {
                if (en.getValue().size() <= 1) {
                    continue;
                }
                PerfEunit anchor = extractUnits.stream()
                        .min(Comparator.comparing(PerfEunit::getSortcode,
                                Comparator.nullsLast(Comparator.naturalOrder())))
                        .orElse(null);
                w.add("W16", "值槽被多个数据提取单元重复接管（" + String.join("、", en.getValue())
                        + "），运行时按单元位次后者覆盖前者", Loc.unit(anchor, g));
            }
        }
    }

    /** 单个被接管挂接的值级校验（值存在/可入池/注册行/快照规则）；shared=true 时附加共评限制 */
    private void checkExtractItem(PerfEunit u, PerfGitem gi, PerfExtractConfig config, Ctx ctx,
                                  Bucket e, PerfGroup g, boolean shared) {
        Map<String, PerfIvalue> liveValues = ctx.valuesByIndid.getOrDefault(gi.getIndid(), List.of())
                .stream().collect(Collectors.toMap(PerfIvalue::getValuekey, v -> v, (a, b) -> a));
        for (Map.Entry<String, PerfExtractConfig.ValueConf> en : config.valuesOf(gi.getId()).entrySet()) {
            String vk = en.getKey();
            PerfExtractConfig.ValueConf vc = en.getValue();
            if (shared && vc.missing() == PerfMissingPolicyEnum.SKIP) {
                e.add("E7", "共评组数据提取不支持「跳过」空值策略（共评组无单元权重可分摊），单元「"
                        + u.getName() + "」的值「" + vk + "」请改用拦住或给默认值", Loc.unit(u, g));
            }
            PerfIvalue iv = liveValues.get(vk);
            if (iv == null) {
                e.add("E7", "单元「" + u.getName() + "」数据提取勾选了已失效的值「" + vk + "」",
                        Loc.unit(u, g));
                continue;
            }
            if (!PerfDataConstants.REGISTERABLE_VALUE_TYPES.contains(iv.getValuetype())) {
                e.add("E7", "仅数字/选项型计分值可入池提取，值「" + iv.getName() + "」类型不支持",
                        Loc.unit(u, g));
                continue;
            }
            List<PerfDataRegister> registers = registersFor(ctx, gi.getIndid(), vk);
            if (registers.isEmpty()) {
                e.add("E7", "计分值「" + iv.getName()
                        + "」尚无启用的数据注册行，请先到数据注册页登记数据源", Loc.unit(u, g));
                continue;
            }
            for (PerfDataRegister reg : registers) {
                String err = PerfExtractRules.checkValueAgainstRegister(reg, iv, vc);
                if (err != null) {
                    e.add("E7", err, Loc.unit(u, g));
                }
            }
        }
    }

    /** 注册行坐标懒加载（同坐标多单元共享一次查询） */
    private List<PerfDataRegister> registersFor(Ctx ctx, String indid, String valuekey) {
        return ctx.registersByCoord.computeIfAbsent(indid + "|" + valuekey,
                k -> perfDataRegisterDao.listEnabledByIndAndValue(indid, valuekey));
    }

    /*--------------------------------- E7b 引用组 ---------------------------------*/

    private void checkRefProjects(Ctx ctx, Bucket e) {
        for (PerfGroupRefproject r : ctx.refs) {
            PerfGroup owner = ctx.groupById.get(r.getGroupid());
            if (owner == null || !"3".equals(owner.getGrouptype())) {
                continue;//E7b 已报
            }
            PerfProject refProject = cachedProject(ctx, r.getRefprojectid());
            if (refProject == null || "9".equals(refProject.getState())) {
                e.add("E7b", "引用项目不存在（可能已被删除）", Loc.ref(r, null, owner));
            } else if (refProject.getId().equals(ctx.project.getId())) {
                e.add("E7b", "引用组不能引用当前项目自身", Loc.ref(r, refProject, owner));
            }
            //同组被引项目唯一
            for (PerfGroupRefproject other : ctx.refsByGroup.getOrDefault(r.getGroupid(), List.of())) {
                if (!other.getId().equals(r.getId())
                        && other.getRefprojectid().equals(r.getRefprojectid())) {
                    e.add("E7b", "该项目已在引用列表中（同组不可重复引用）", Loc.ref(r, refProject, owner));
                    break;
                }
            }
            if (!INST_AGGRS.contains(r.getInstaggr())) {
                e.add("E7b", "实例聚合方式非法（avg/sum/last/max/min）:" + r.getInstaggr(),
                        Loc.ref(r, refProject, owner));
            }
            if (!MISSING_POLICIES.contains(r.getMissingpolicy())) {
                e.add("E7b", "实例缺失策略非法（skip/zero/block）:" + r.getMissingpolicy(),
                        Loc.ref(r, refProject, owner));
            }
            if (r.getWeight() != null
                    && (r.getWeight().compareTo(BigDecimal.ZERO) < 0
                    || r.getWeight().compareTo(HUNDRED) > 0)) {
                e.add("E7b", "引用项目权重须在 0~100 之间:" + r.getWeight(), Loc.ref(r, refProject, owner));
            }
        }
        //项目间循环引用兜底复扫（添加期已拦）：被引项目能否沿引用关系回到本项目。
        //L6/L7：只扫有效行——宿主必须是引用组、被引项目存在，自引行跳过（"不能引用自身"
        //已单独记录，环是长度≥2 的形态；脏边不参与环判定，避免同缺陷双卡/误报）
        for (PerfGroupRefproject r : ctx.refs) {
            PerfGroup owner = ctx.groupById.get(r.getGroupid());
            if (owner == null || !"3".equals(owner.getGrouptype())) {
                continue;
            }
            PerfProject refProject = cachedProject(ctx, r.getRefprojectid());
            if (refProject == null || "9".equals(refProject.getState())
                    || refProject.getId().equals(ctx.project.getId())) {
                continue;
            }
            if (reaches(r.getRefprojectid(), ctx.project.getId(), new HashSet<>(), ctx)) {
                e.add("E7b", "引用将形成项目间循环（引用链最终回到本项目）",
                        Loc.ref(r, refProject, owner));
            }
        }
    }

    /** 沿"项目→它引用的项目"BFS（引用行数据以当前校验快照+库内既有引用关系混合判定） */
    private boolean reaches(String fromProjectId, String targetProjectId, Set<String> guard, Ctx ctx) {
        if (fromProjectId.equals(targetProjectId)) {
            return true;
        }
        guard.add(fromProjectId);
        //优先用本项目快照中的有效出边（宿主=引用组，L7）；跨项目出边查库并记忆化（N4）
        List<String> targets;
        if (fromProjectId.equals(ctx.project.getId())) {
            targets = ctx.refs.stream()
                    .filter(r -> {
                        PerfGroup owner = ctx.groupById.get(r.getGroupid());
                        return owner != null && "3".equals(owner.getGrouptype());
                    })
                    .map(PerfGroupRefproject::getRefprojectid)
                    .distinct().toList();
        } else {
            targets = ctx.refTargetsCache.computeIfAbsent(fromProjectId,
                    perfGroupRefprojectDao::findRefTargets);
        }
        for (String t : targets) {
            if (!guard.contains(t) && reaches(t, targetProjectId, guard, ctx)) {
                return true;
            }
        }
        return false;
    }

    /*--------------------------------- E8 等次 ---------------------------------*/

    private void checkGrades(Ctx ctx, Bucket e, Bucket w) {
        String nograde = StringUtils.defaultIfBlank(ctx.project.getNograde(), "0");
        if (!"0".equals(nograde) && !"1".equals(nograde)) {
            e.add("E8", "不定档标志非法（0定档 1不定档）:" + nograde,
                    Loc.project(ctx.project.getId(), ctx.project.getName()));
            return;
        }
        if ("1".equals(nograde)) {
            //NOGRADE=1：项目级 rrule 必须为空（保存期 updateProject 已硬拦，E8 兜底直调 API/脏数据）
            if (ctx.rules != null && !ctx.rules.isEmpty()) {
                e.add("E8", "不定档项目不能配置结果运用规则，现有 " + ctx.rules.size() + " 条，"
                        + "请在设计页「结果规则」窗口删除（定位：设计页→结果规则）",
                        Loc.project(ctx.project.getId(), ctx.project.getName()));
            }
            return;
        }
        String normGradeJson = null;
        try {
            normGradeJson = PerfGradeUtils.normalize(ctx.project.getGradejson(), "0");
        } catch (RuntimeException ex) {
            e.add("E8", ex.getMessage(), Loc.project(ctx.project.getId(), ctx.project.getName()));
        }
        if (normGradeJson != null) {
            checkGradeTree(ctx, normGradeJson, e, w);
        }
        checkRrules(ctx, e);
    }

    /*--------------------------------- E8+ 分档树跨结构勾稽（F4）---------------------------------*/

    private static final java.util.regex.Pattern GRADE_NODE_REF =
            java.util.regex.Pattern.compile("\\{node\\.([a-z][a-z0-9_]*)\\.total}");
    private static final java.util.regex.Pattern GRADE_PARAM_REF =
            java.util.regex.Pattern.compile("\\{param\\.([a-z][a-z0-9_.]*)}");

    /**
     * E8+ 后半（F4）：保存闸只管无上下文结构，此处有方案上下文——
     * 条件/资格中 {node.x.total} 组键存在、{param.x} 已声明；
     * 三类提醒（W13）：未使用档、score 区间留口、condition 末位非兜底。
     */
    private void checkGradeTree(Ctx ctx, String normJson, Bucket e, Bucket w) {
        org.farm2.perf.engine.model.grade.GradeEnvelope env;
        try {
            env = org.farm2.perf.service.impl.GradeTreeParser.parse(normJson);
        } catch (RuntimeException ex) {
            e.add("E8", ex.getMessage(), Loc.project(ctx.project.getId(), ctx.project.getName()));
            return;
        }
        Set<String> grpkeys = new HashSet<>();
        for (PerfGroup g : ctx.groups) {
            if (StringUtils.isNotBlank(g.getGrpkey())) {
                grpkeys.add(g.getGrpkey());
            }
        }
        Set<String> usedGradeKeys = new HashSet<>();
        int rootIdx = 0;
        for (org.farm2.perf.engine.model.grade.GradeNode root : env.getRoots()) {
            rootIdx++;
            walkGradeTree(root, "根规则" + rootIdx, grpkeys, usedGradeKeys, ctx, e, w);
        }
        for (org.farm2.perf.engine.model.grade.GradeDef def : env.getGrades().values()) {
            if (!usedGradeKeys.contains(def.getKey())) {
                w.add("W13", "等次「" + def.getName() + "（" + def.getKey() + "）」已在档字典定义，"
                        + "但分档树没有任何分支定到该档（配了不会生效；若不用请删除该档）",
                        Loc.project(ctx.project.getId(), ctx.project.getName()));
            }
        }
    }

    private void walkGradeTree(org.farm2.perf.engine.model.grade.GradeNode node, String path,
                               Set<String> grpkeys, Set<String> usedGradeKeys,
                               Ctx ctx, Bucket e, Bucket w) {
        if (node.isLeaf()) {
            usedGradeKeys.add(node.getGradeKey());
            return;
        }
        List<org.farm2.perf.engine.model.grade.GradeBranch> branches =
                node.getChildren() == null ? List.of() : node.getChildren();
        java.math.BigDecimal prevHi = null;
        for (int i = 0; i < branches.size(); i++) {
            org.farm2.perf.engine.model.grade.GradeBranch b = branches.get(i);
            String here = path + "分支" + (i + 1);
            //score：相邻区间留口提醒（缺口者=不入档）
            if ("score".equals(node.getType())) {
                if (prevHi != null && b.getLo() != null && b.getLo().compareTo(prevHi) > 0) {
                    w.add("W13", "分档树「" + path + "」存在区间留口：总分落在 ["
                            + prevHi.stripTrailingZeros().toPlainString() + ","
                            + b.getLo().stripTrailingZeros().toPlainString()
                            + ") 的人不入档；如非刻意请让区间首尾衔接，或在条件归类中显式分流",
                            Loc.project(ctx.project.getId(), ctx.project.getName()));
                }
                if (b.getHi() != null) {
                    prevHi = b.getHi();
                }
            }
            //condition：末位兜底提醒
            if ("condition".equals(node.getType()) && i == branches.size() - 1
                    && !looksLikeCatchAll(b.getExpr())) {
                w.add("W13", "分档树「" + path + "」最后一个条件不是兜底形态（如 1==1），"
                        + "所有条件均不满足的人将不入档", Loc.project(ctx.project.getId(), ctx.project.getName()));
            }
            //条件/资格表达式坐标勾稽
            if (b.getExpr() != null) {
                checkGradeExpr(b.getExpr(), here + "条件", grpkeys, ctx, e);
            }
            if (b.getQualExpr() != null) {
                checkGradeExpr(b.getQualExpr(), here + "名额资格", grpkeys, ctx, e);
            }
            if (b.getNode() != null) {
                walkGradeTree(b.getNode(), here, grpkeys, usedGradeKeys, ctx, e, w);
            }
        }
    }

    /** 弱判兜底形态：true / 1==1 / 1 == 1（去空白比较） */
    private boolean looksLikeCatchAll(String expr) {
        if (expr == null) {
            return false;
        }
        String s = expr.replaceAll("\\s+", "");
        return "true".equals(s) || "1==1".equals(s);
    }

    /** 树条件坐标勾稽：{node.组grpkey.total} 组存在、{param.key} 已声明 */
    private void checkGradeExpr(String expr, String here, Set<String> grpkeys, Ctx ctx, Bucket e) {
        var nm = GRADE_NODE_REF.matcher(expr);
        while (nm.find()) {
            if (!grpkeys.contains(nm.group(1))) {
                e.add("E8", here + " 引用了不存在的分组「" + nm.group(1)
                        + "」（{node.组键.total} 只能取本项目已定义组的钳制后组分），请检查组键拼写",
                        Loc.project(ctx.project.getId(), ctx.project.getName()));
            }
        }
        var pm = GRADE_PARAM_REF.matcher(expr);
        while (pm.find()) {
            if (!ctx.paramKeys.contains(pm.group(1))) {
                e.add("E8", here + " 引用了未声明的参数「" + pm.group(1)
                        + "」，请先在评价组外部参数中声明", Loc.project(ctx.project.getId(), ctx.project.getName()));
            }
        }
    }


    /**
     * E8 的结果规则段（F7）：逐条校等次/触发勾稽/事件身份串/参数规格。
     * 与保存期同源（PerfRruleUtils），但此处只收集不抛——单条坏数据记 Finding 后继续；
     * loc 复用 project 类型（报告无 rrule 定位枚举，文案指路设计页结果规则窗，详设 M7）。
     */
    private void checkRrules(Ctx ctx, Bucket e) {
        if (ctx.rules == null || ctx.rules.isEmpty()) {
            return;
        }
        Set<String> gradeKeys = PerfRruleUtils.gradeKeysOf(ctx.project.getGradejson());
        for (PerfRrule rule : ctx.rules) {
            String label = "结果规则[" + StringUtils.defaultString(rule.getGrade()) + "·"
                    + triggerSummary(rule.getTriggertype(), rule.getTrignum()) + "→"
                    + StringUtils.defaultString(rule.getActiontype()) + "]";
            String locHint = "（定位：设计页→结果规则）";
            try {
                PerfRruleUtils.checkGrade(rule.getGrade(), gradeKeys);
            } catch (RuntimeException ex) {
                e.add("E8", label + " " + ex.getMessage() + locHint,
                        Loc.project(ctx.project.getId(), ctx.project.getName()));
            }
            EventDefinition eventDef = null;
            try {
                eventDef = PerfRruleUtils.requireEvent(rule.getActiontype());
            } catch (RuntimeException ex) {
                e.add("E8", label + " " + ex.getMessage() + locHint,
                        Loc.project(ctx.project.getId(), ctx.project.getName()));
            }
            try {
                PerfRruleUtils.normalizeTrigNum(rule.getTriggertype(), rule.getTrignum());
            } catch (RuntimeException ex) {
                e.add("E8", label + " " + ex.getMessage() + locHint,
                        Loc.project(ctx.project.getId(), ctx.project.getName()));
            }
            if (eventDef != null) {
                try {
                    PerfRruleUtils.normalizeParasJson(rule.getParasjson(), eventDef);
                } catch (RuntimeException ex) {
                    e.add("E8", label + " 事件参数：" + ex.getMessage() + locHint,
                            Loc.project(ctx.project.getId(), ctx.project.getName()));
                }
            }
        }
    }

    private String triggerSummary(String type, Integer num) {
        if ("1".equals(type)) {
            return "当次";
        }
        if ("2".equals(type)) {
            return "连续" + (num == null ? "N" : num) + "次";
        }
        if ("3".equals(type)) {
            return "累计" + (num == null ? "N" : num) + "次";
        }
        return StringUtils.defaultString(type);
    }

    /*--------------------------------- E12 参数 + W8 ---------------------------------*/

    private void checkParams(Ctx ctx, Bucket e, Bucket w) {
        for (PerfGroup g : ctx.groups) {
            if (StringUtils.isBlank(g.getParamjson())) {
                continue;
            }
            if (!PerfGroupType.isEvalLike(g.getGrouptype())) {
                e.add("E12", "外部参数只能在环评组/共评组声明", Loc.group(g));
                continue;
            }
            Set<String> otherKeys = new HashSet<>();
            for (PerfGroup other : ctx.groups) {
                if (!other.getId().equals(g.getId())) {
                    otherKeys.addAll(PerfParamJsonUtils.keys(other.getParamjson()));
                }
            }
            String normalized;
            try {
                normalized = PerfParamJsonUtils.normalize(g.getParamjson(), otherKeys);
            } catch (RuntimeException ex) {
                e.add("E12", ex.getMessage(), Loc.group(g));
                continue;
            }
            //W8：参数引用的被引项目不存在（不阻断定义，P4 取数才失败）
            if (normalized != null) {
                JSONArray arr = JSON.parseArray(normalized);
                for (Object o : arr) {
                    if (!(o instanceof Map)) {
                        continue;
                    }
                    String refProjectId = ((JSONObject) o).getString("refprojectid");
                    PerfProject refProject = refProjectId == null ? null : cachedProject(ctx, refProjectId);
                    if (refProject == null || "9".equals(refProject.getState())) {
                        w.add("W8", "参数引用的项目「" + refProjectId + "」不存在，P4 取数时该参数无值",
                                Loc.group(g));
                    }
                }
            }
        }
    }

    /*--------------------------------- E7 项目级 POSTSCOPE（P4-F1 三维） ---------------------------------*/

    private void checkPostscope(Ctx ctx, Bucket e) {
        if (StringUtils.isBlank(ctx.project.getPostscope())) {
            return;
        }
        String normalized;
        try {
            normalized = PerfScopeJsonUtils.normalizeScope(ctx.project.getPostscope(), "考核范围", false);
        } catch (RuntimeException ex) {
            e.add("E7", ex.getMessage(), Loc.project(ctx.project.getId(), ctx.project.getName()));
            return;
        }
        if (normalized == null) {
            return;
        }
        PerfScopeJsonUtils.ScopeParts parts = PerfScopeJsonUtils.extract(normalized);
        PerfValidateFinding.Loc loc = Loc.project(ctx.project.getId(), ctx.project.getName());
        if (perfProjectDao.countEnabledPositions(parts.posts()) != parts.posts().size()) {
            e.add("E7", "考核范围中存在已停用或不存在的岗位，请重新选择", loc);
        }
        if (perfProjectDao.countEnabledOrgs(parts.orgs()) != parts.orgs().size()) {
            e.add("E7", "考核范围中存在已停用或不存在的机构，请重新选择", loc);
        }
        if (perfProjectDao.countEnabledRoles(parts.roles()) != parts.roles().size()) {
            e.add("E7", "考核范围中存在已停用或不存在的角色，请重新选择", loc);
        }
    }

    /*--------------------------------- W2/W3 指标配置启发式 ---------------------------------*/

    private void checkIndicatorWarnings(Ctx ctx, Bucket w) {
        for (PerfGroup g : ctx.groups) {
            if (!PerfGroupType.isEvalLike(g.getGrouptype())) {
                continue;
            }
            List<PerfGitem> items = ctx.gitemsByGroup.getOrDefault(g.getId(), List.of());
            int n = items.size();
            //W2：环评组/共评组指标数 3~7（0 由 E1 报）
            if (n > 0 && (n < 3 || n > 7)) {
                w.add("W2", "环评组/共评组挂接 " + n + " 个指标，建议控制在 3~7 个（评价表可读性）", Loc.group(g));
            }
            //W3：单指标权重>50%（组内存在按权重合计票分的单元即校验；P4-F0 ITEMAGG 已下沉单元）
            boolean anyWeightedItem = ctx.unitsByGroup.getOrDefault(g.getId(), List.of()).stream()
                    .anyMatch(u -> "weighted_sum".equals(StringUtils.defaultIfBlank(u.getItemagg(), "weighted_sum")));
            if (anyWeightedItem) {
                for (PerfGitem gi : items) {
                    if (gi.getWeight() != null && gi.getWeight().compareTo(new BigDecimal("50")) > 0) {
                        w.add("W3", "指标权重 " + gi.getWeight().toPlainString()
                                        + "% 超过 50%，单指标对组结果影响过大",
                                Loc.gitem(gi, ctx.indicatorById.get(gi.getIndid()), g));
                    }
                }
            }
        }
    }

    /** 公式是否以词边界提到某 key（前后非小写字母/数字/下划线；防 ab/abc 前缀互串） */
    private boolean formulaMentionsKey(String formula, String key) {
        if (StringUtils.isBlank(formula) || key == null || key.isEmpty()) {
            return false;
        }
        return java.util.regex.Pattern.compile("(?<![a-z0-9_])"
                + java.util.regex.Pattern.quote(key) + "(?![a-z0-9_])").matcher(formula).find();
    }

    /*--------------------------------- 基础设施 ---------------------------------*/

    private PerfProject cachedProject(Ctx ctx, String projectId) {
        if (projectId == null) {
            return null;
        }
        if (ctx.refProjectCache.containsKey(projectId)) {
            return ctx.refProjectCache.get(projectId);
        }
        PerfProject p = perfProjectDao.findById(projectId);
        ctx.refProjectCache.put(projectId, p);
        return p;
    }

    private PerfValidateReport buildReport(Bucket errors, Bucket warnings) {
        Comparator<PerfValidateFinding> sorter = Comparator
                .comparing(PerfValidateFinding::getCode)
                .thenComparing(f -> f.getLoc() == null ? "" : StringUtils.defaultString(f.getLoc().getName()))
                .thenComparing(PerfValidateFinding::getMessage);
        errors.list.sort(sorter);
        warnings.list.sort(sorter);
        PerfValidateReport report = new PerfValidateReport();
        report.setErrors(errors.list);
        report.setWarnings(warnings.list);
        report.setErrorCount(errors.list.size());
        report.setWarningCount(warnings.list.size());
        return report;
    }
}
