package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.constant.PerfGroupType;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.dto.PerfGroupAddDto;
import org.farm2.perf.dto.PerfGroupEditDto;
import org.farm2.perf.service.PerfGroupServiceInter;
import org.farm2.perf.service.PerfWindowDependencyValidator;
import org.farm2.perf.utils.PerfFormulaUtils;
import org.farm2.perf.utils.PerfKeyValidUtils;
import org.farm2.perf.utils.PerfParamJsonUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 项目内分组树维护（P2-F2 设计器骨架）。
 * <p>
 * 结构规则（P2-详设 §4.3/§8.2，拍板 P2-7）：
 * ①每项目恰一根组（随项目同事务生成），根组不可删/移/改型，WEIGHT 恒 NULL；
 * ②只能挂聚合组（GROUPTYPE=1，根也是聚合）下；评价组（2）必为叶；
 * ③GRPKEY 小写规则+保留词、项目内唯一、创建锁定；所有查询/移动带 PROJECTID 作用域；
 * ④移动防移入自身子孙，落目标层末位，子孙 TREECODE 重建；
 * ⑤权重/分数全线小数位 ≤2（2026-10-25 系统默认精度口径，存储列 decimal 不动）。
 *
 * @author farm2-perf
 */
@Service
public class PerfGroupServiceImpl implements PerfGroupServiceInter {

    /** 权重/分数小数位上限（系统默认精度） */
    private static final int SCORE_SCALE = 2;
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Autowired
    private PerfGroupDao perfGroupDao;
    @Autowired
    private PerfProjectDao perfProjectDao;
    @Autowired
    private PerfEunitDao perfEunitDao;
    @Autowired
    private PerfGitemDao perfGitemDao;
    @Autowired
    private PerfIndicatorDao perfIndicatorDao;
    @Autowired
    private PerfIvalueDao perfIvalueDao;
    @Autowired
    private org.farm2.perf.dao.PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Autowired
    private org.farm2.perf.dao.PerfTdataGroupDao perfTdataGroupDao;
    @Autowired
    private PerfWindowDependencyValidator windowDependencyValidator;
    @Autowired
    private org.farm2.perf.service.PerfProjectPubstateServiceInter pubstateService;

    @Override
    public DataResult getTreeData(String projectId) {
        if (StringUtils.isBlank(projectId)) {
            throw new RuntimeException("projectId 不能为空");
        }
        //大写列扁平行；移动目标选择树/角标计数前端自行组树
        return perfGroupDao.queryData(DataQuery.getInstance()
                .addRule(new DBRule("PROJECTID", projectId, "="))
                .addRule(new DBRule("STATE", "1", "="))
                .setCount(false).setPageSizeAll());
    }

    @Override
    public List<PerfGroup> listByProject(String projectId) {
        return perfGroupDao.findAllByProject(projectId);
    }

    @Transactional
    @Override
    public PerfGroup addGroup(PerfGroupAddDto dto) {
        PerfProject project = getExistingProject(dto.getProjectid());
        String grpkey = StringUtils.trimToNull(dto.getGrpkey());
        PerfKeyValidUtils.validateShortKey(grpkey, "分组标识");
        if (perfGroupDao.findByProjectAndGrpKey(project.getId(), grpkey) != null) {
            throw new RuntimeException("分组标识在本项目已存在:" + grpkey);
        }
        //E3 跨表查重反向一半：GRPKEY 也不能撞同项目 UNITKEY（公式坐标同空间）
        if (perfEunitDao.findByProjectAndUnitKey(project.getId(), grpkey) != null) {
            throw new RuntimeException("分组标识与本项目评价人单元标识重名:" + grpkey);
        }
        String grouptype = dto.getGrouptype();
        if (!PerfGroupType.ALL.contains(grouptype)) {
            throw new RuntimeException("组类型非法（1聚合组 2环评组 3引用组 4共评组）:" + grouptype);
        }
        String name = StringUtils.trimToEmpty(dto.getName());
        if (name.isEmpty()) {
            throw new RuntimeException("分组名称不能为空");
        }
        //父组：必须存在、同项目、聚合组；根唯一→不许挂 NONE
        String parentId = StringUtils.trimToNull(dto.getParentid());
        if (parentId == null || "NONE".equals(parentId)) {
            throw new RuntimeException("新分组必须挂在某个组下（根组由系统创建，唯一）");
        }
        PerfGroup parent = perfGroupDao.findById(parentId);
        FarmExceptionUtils.throwNullEx(parent, I18n.msg("父分组不存在:?", parentId));
        if (!project.getId().equals(parent.getProjectid())) {
            throw new RuntimeException("不能跨项目挂接分组");
        }
        if (!PerfGroupType.AGGREGATE.equals(parent.getGrouptype())) {
            throw new RuntimeException("环评组/共评组/引用组下不能再建分组（叶子组）:" + parent.getName());
        }

        PerfGroup entity = new PerfGroup();
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        entity.setState("1");
        entity.setProjectid(project.getId());
        entity.setParentid(parentId);
        entity.setTreecode("");//先占位，插入后按 父TREECODE+自身ID 回填
        entity.setSortcode(nextSort(parentId));
        entity.setGrpkey(grpkey);
        entity.setName(name);
        entity.setGrouptype(grouptype);
        //权重可在建组弹窗顺手配（2026-12 界面简化）；空=未配 NULL（按 0+warning），口径同面板编辑口
        entity.setWeight(checkRatio(dto.getWeight(), "权重"));
        entity.setMaxscore(null);
        entity.setMinscore(BigDecimal.ZERO);//R43 下限默认 0
        entity.setInitscore(BigDecimal.ZERO);
        entity.setChildaggr("weighted_sum");//默认按权重加权和（P2-16）
        //票内汇总 ITEMAGG/FORMULAITEM 已于 P4-F0 下沉到 perf_eunit（单元默认 weighted_sum）
        perfGroupDao.insert(entity);
        initTreeCode(entity.getId());
        //PUB-2：方案结构写口成功后项目自动回草稿
        pubstateService.touchToDraft(project.getId());
        return entity;
    }

    @Transactional
    @Override
    public void editGroup(String id, PerfGroupEditDto dto) {
        PerfGroup exist = getExistingGroup(id);
        String name = StringUtils.trimToEmpty(dto.getName());
        if (name.isEmpty()) {
            throw new RuntimeException("分组名称不能为空");
        }
        boolean isRoot = "NONE".equals(exist.getParentid());
        BigDecimal weight = dto.getWeight();
        if (isRoot) {
            //根组权重恒 NULL（即使前端绕传）
            weight = null;
        } else {
            weight = checkRatio(weight, "权重");
        }
        BigDecimal maxscore = checkScore(dto.getMaxscore(), "组上限分");
        //R43：下限分允许负数（扣分业务），空按 0；不大于上限分
        BigDecimal minscore = checkMinScore(dto.getMinscore(), maxscore);
        //R5/F3：加减分双线封顶（⑦VETO add 正/负独立累计钳制；空=不限）
        BigDecimal capplus = checkScore(dto.getCapplus(), "加分封顶");
        BigDecimal capminus = checkScore(dto.getCapminus(), "扣分封顶");
        BigDecimal initscore = dto.getInitscore() == null ? BigDecimal.ZERO
                : checkScore(dto.getInitscore(), "起始分");
        String childaggr = checkAggr(dto.getChildaggr(), "下级汇总方式");
        String groupType = exist.getGrouptype();
        //只读他组（F4 进白名单）：仅环评组（2）可配；共评组（4）不做来源回显，其余组型强制清空。
        //F2c-2：评价窗口已下沉单元，组不再存 windjson
        boolean isEnv = PerfGroupType.isEnv(groupType);
        //评价类叶组（2 环评 / 4 共评）：可声明外部参数、可挂单元与挂接
        boolean isEvalLike = PerfGroupType.isEvalLike(groupType);
        String refgroups = isEnv ? checkRefgroups(dto.getRefgroups(), exist) : null;

        //F5：外部参数声明（环评/共评评价类叶组；项目级命名空间，先归一拿到本组 key 再供公式校验）
        String paramjson = isEvalLike
                ? PerfParamJsonUtils.normalize(dto.getParamjson(), otherParamKeys(exist)) : null;
        //FORMULA：环评组走 CHILD（单元/子组/引用汇总），共评组走 ITEM（指标项→组）；
        //FORMULAITEM 指标汇总 P4-F0 起在评分单元上校验（共评组单元隐藏该字段）
        String formula = checkAggrFormula(dto.getFormula(), childaggr, exist, paramjson);

        //F5 审查修复 M2：参数声明收缩（含清空）时，被移除 key 仍被他组公式引用则拦——
        //参数是项目级命名空间，否则他组此后任何保存（重校全项目 paramjson）必报"未声明的参数"被卡死
        if (isEvalLike) {
            Set<String> removed = PerfParamJsonUtils.keys(exist.getParamjson());
            removed.removeAll(PerfParamJsonUtils.keys(paramjson));
            if (!removed.isEmpty()) {
                List<String> blockedBy = findGroupsReferencingParams(exist.getProjectid(), exist.getId(), removed);
                if (!blockedBy.isEmpty()) {
                    throw new RuntimeException("参数「" + String.join("、", removed)
                            + "」仍被以下组的公式引用，请先改公式再移除声明:" + String.join("、", blockedBy));
                }
            }
        }

        //白名单更新：grpkey/grouptype/parentid/projectid 锁定不走本口
        boolean needClearWeight = !isRoot && weight == null && exist.getWeight() != null;
        boolean needClearMax = maxscore == null && exist.getMaxscore() != null;
        boolean needClearCapPlus = capplus == null && exist.getCapplus() != null;
        boolean needClearCapMinus = capminus == null && exist.getCapminus() != null;
        boolean needClearRefs = refgroups == null && exist.getRefgroups() != null;
        boolean needClearFormula = formula == null && exist.getFormula() != null;
        boolean needClearParam = paramjson == null && exist.getParamjson() != null;
        exist.setName(name);
        exist.setWeight(weight);
        exist.setMaxscore(maxscore);
        exist.setMinscore(minscore);
        exist.setCapplus(capplus);
        exist.setCapminus(capminus);
        exist.setInitscore(initscore);
        exist.setChildaggr(childaggr);
        exist.setRefgroups(refgroups);
        exist.setFormula(formula);
        exist.setParamjson(paramjson);
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        perfGroupDao.update(exist);
        //通用 update 跳过 null 列：清空类字段走专用 SET NULL
        if (needClearWeight) {
            perfGroupDao.clearWeight(id);
        }
        if (needClearMax) {
            perfGroupDao.clearMaxscore(id);
        }
        if (needClearCapPlus) {
            perfGroupDao.clearCapplus(id);
        }
        if (needClearCapMinus) {
            perfGroupDao.clearCapminus(id);
        }
        if (needClearRefs) {
            perfGroupDao.clearRefgroups(id);
        }
        if (needClearFormula) {
            perfGroupDao.clearFormula(id);
        }
        if (needClearParam) {
            perfGroupDao.clearParamjson(id);
        }
        //同父位次重排（上移/下移菜单；非空=目标位次，FarmSortUtils 同父重排，根组不动）
        if (dto.getSortcode() != null && !"NONE".equals(exist.getParentid())) {
            List<PerfGroup> siblings = new ArrayList<>(perfGroupDao.findAllByProject(exist.getProjectid())
                    .stream().filter(g -> Objects.equals(g.getParentid(), exist.getParentid())).toList());
            FarmSortUtils.doSort(siblings, id, dto.getSortcode(),
                    PerfGroup::getId, PerfGroup::getSortcode,
                    PerfGroup::setSortcode, perfGroupDao::update);
        }
        //F2c-1：REFGROUPS 编辑后跑窗口依赖全图校验（时序+环检测；三入口同一把尺，§19.3）
        windowDependencyValidator.validateOrThrow(
                perfGroupDao.findAllByProject(exist.getProjectid()),
                perfEunitDao.findAllByProject(exist.getProjectid()));
        //PUB-2：方案结构写口成功后项目自动回草稿
        pubstateService.touchToDraft(exist.getProjectid());
    }

    /**
     * 组级汇总公式校验（F5，§3.2-B/E5）：childaggr=formula 时 FORMULA 必填。
     * 环评组（2）/聚合/根/引用走 CHILD 场景（本组单元 total、直接子组、引用行）；
     * 共评组（4）无单元层，组公式直接引用指标项 {@code {ind.*}/{weight.*}/{param.*}/{sheet.coef}}，
     * 走 ITEM 场景。非公式场景返回 null（调用方走清空）。
     */
    private String checkAggrFormula(String raw, String childaggr,
                                    PerfGroup exist, String selfParamJson) {
        if (!"formula".equals(childaggr)) {
            return null;
        }
        PerfFormulaUtils.Scope scope = PerfGroupType.isShared(exist.getGrouptype())
                ? PerfFormulaUtils.Scope.ITEM : PerfFormulaUtils.Scope.CHILD;
        PerfFormulaUtils.Ctx ctx = buildFormulaCtx(exist, selfParamJson, scope);
        return PerfFormulaUtils.checkFormula(raw, scope, ctx);
    }

    /**
     * 设计期组公式试编译（2026-11-27 公式编辑器推广，不写库、公式错误不抛）：
     * 上下文按库内当前结构装配（buildFormulaCtx，与保存闸同源同尺子），
     * checkFormula 的全部静态勾稽+Aviator 真编译结论转成中文消息返回。
     * 组已删除走错误消息（保持端点恒 200）；groupId 缺失/作用域非法属请求形状问题，直接抛。
     */
    @Override
    public String checkGroupExpr(String groupId, String expr, String scopeText) {
        if (StringUtils.isBlank(groupId)) {
            throw new RuntimeException("组公式试编译缺少 groupId");
        }
        final PerfFormulaUtils.Scope scope;
        if ("CHILD".equals(scopeText)) {
            scope = PerfFormulaUtils.Scope.CHILD;
        } else if ("ITEM".equals(scopeText)) {
            scope = PerfFormulaUtils.Scope.ITEM;
        } else {
            throw new RuntimeException("组公式试编译作用域非法（仅支持 CHILD/ITEM）:" + scopeText);
        }
        PerfGroup self = perfGroupDao.findById(groupId);
        if (self == null || "9".equals(self.getState())) {
            return "分组不存在或已被删除，请刷新设计器后重试";
        }
        //入口防御（L5）：scope 必须与组型槽位匹配——保存闸按组型权威推导 scope，
        //试编译不得对错误组合给出"通过"的异尺子咨询结论。环评组（2）两槽位皆可
        //（CHILD=单元汇总到组；ITEM=单元窗票内公式以本组为锚）；共评组（4）仅 ITEM；
        //聚合/根（1）/引用（3）仅 CHILD。
        String type = self.getGrouptype();
        boolean legal = scope == PerfFormulaUtils.Scope.ITEM
                ? PerfGroupType.ENV.equals(type) || PerfGroupType.isShared(type)
                : PerfGroupType.AGGREGATE.equals(type) || PerfGroupType.ENV.equals(type)
                    || PerfGroupType.REF.equals(type);
        if (!legal) {
            throw new RuntimeException("作用域 " + scopeText + " 与分组类型不匹配（组型 " + type + "）");
        }
        //设计期校验看库内已保存结构：参数/挂接未保存时本就不在上下文内，与保存期语义一致
        PerfFormulaUtils.Ctx ctx = buildFormulaCtx(self, self.getParamjson(), scope);
        try {
            PerfFormulaUtils.checkFormula(expr, scope, ctx);
            return null;
        } catch (RuntimeException e) {
            //null message 兜底（L4）：契约是 null=通过，未包装异常（如裸 NPE）不得翻转成 valid=true
            return StringUtils.defaultIfBlank(e.getMessage(), "表达式校验异常，请联系管理员");
        }
    }

    /** 装配 E5 校验上下文（批量查询，不逐引用查库）。CHILD 装子组/单元；ITEM（共评组）装本组挂接指标值 */
    private PerfFormulaUtils.Ctx buildFormulaCtx(PerfGroup self, String selfParamJson,
                                                 PerfFormulaUtils.Scope scope) {
        PerfFormulaUtils.Ctx ctx = new PerfFormulaUtils.Ctx();
        ctx.self = self;
        List<PerfGroup> allGroups = perfGroupDao.findAllByProject(self.getProjectid());
        //项目参数声明集=全项目评价组 PARAMJSON（本组按归一后的入参计）
        Set<String> paramKeys = new java.util.LinkedHashSet<>();
        for (PerfGroup g : allGroups) {
            if (g.getId().equals(self.getId())) {
                paramKeys.addAll(PerfParamJsonUtils.keys(selfParamJson));
            } else {
                paramKeys.addAll(PerfParamJsonUtils.keys(g.getParamjson()));
            }
        }
        ctx.paramKeys = paramKeys;
        //直接子组（聚合组/根组的下级）；引用组（GROUPTYPE=3）的直接下级=引用行，
        //公式坐标锚=被引项目 PROKEY（2026-10-29 拍板方案 A；伪组仅承载校验所需字段）
        if ("3".equals(self.getGrouptype())) {
            for (org.farm2.perf.domain.PerfGroupRefproject r
                    : perfGroupRefprojectDao.findByGroup(self.getId())) {
                PerfProject refProject = perfProjectDao.findById(r.getRefprojectid());
                if (refProject != null) {
                    PerfGroup pseudo = new PerfGroup();
                    pseudo.setId(r.getId());
                    pseudo.setGrpkey(refProject.getProkey());
                    pseudo.setName(refProject.getName());
                    ctx.childByKey.put(refProject.getProkey(), pseudo);
                }
            }
        } else {
            for (PerfGroup child : allGroups) {
                if (self.getId().equals(child.getParentid())) {
                    ctx.childByKey.put(child.getGrpkey(), child);
                }
            }
        }
        //本组单元（评价组的直接下级；CHILD 仅取 total）
        for (PerfEunit u : perfEunitDao.findByGroup(self.getId())) {
            ctx.unitByKey.put(u.getUnitkey(), u);
        }
        //纯收集子组（结构上永不出分）：CHILD 公式引用即 E5 硬拦，口径同引擎 hasScorableItem
        Map<String, List<PerfGitem>> gitemsByGroup = new LinkedHashMap<>();
        for (PerfGitem gi : perfGitemDao.findAllByProject(self.getProjectid())) {
            gitemsByGroup.computeIfAbsent(gi.getGroupid(), k -> new ArrayList<>()).add(gi);
        }
        List<String> indids = gitemsByGroup.values().stream().flatMap(List::stream)
                .map(PerfGitem::getIndid).distinct().toList();
        Map<String, List<PerfIvalue>> valuesByIndid = new LinkedHashMap<>();
        if (!indids.isEmpty()) {
            for (PerfIvalue v : perfIvalueDao.findByIndids(indids)) {
                valuesByIndid.computeIfAbsent(v.getIndid(), k -> new ArrayList<>()).add(v);
            }
        }
        ctx.nonScorableChildNames.putAll(PerfFormulaUtils.collectNonScorableChildren(
                self, allGroups,
                gid -> PerfFormulaUtils.hasScorableItem(gid, gitemsByGroup, valuesByIndid)));
        //ITEM 场景（共评组 4 型组公式）：装本组挂接指标 INDKEY→值清单，供 {ind.*}/{weight.*} 勾稽
        if (scope == PerfFormulaUtils.Scope.ITEM) {
            for (PerfGitem gi : perfGitemDao.findByGroup(self.getId())) {
                for (PerfIndicator ind : perfIndicatorDao.findByIds(List.of(gi.getIndid()))) {
                    ctx.valuesByIndKey.put(ind.getIndkey(), perfIvalueDao.findByIndid(gi.getIndid()));
                }
            }
        }
        return ctx;
    }

    /** 项目内其他组已声明的参数 key（本组 PARAMJSON 跨组唯一校验用） */
    private Set<String> otherParamKeys(PerfGroup self) {
        Set<String> keys = new java.util.LinkedHashSet<>();
        for (PerfGroup g : perfGroupDao.findAllByProject(self.getProjectid())) {
            if (!g.getId().equals(self.getId())) {
                keys.addAll(PerfParamJsonUtils.keys(g.getParamjson()));
            }
        }
        return keys;
    }

    @Transactional
    @Override
    public void deleteGroup(String id) {
        PerfGroup exist = getExistingGroup(id);
        if ("NONE".equals(exist.getParentid())) {
            throw new RuntimeException("根组「" + exist.getName() + "」不可删除");
        }
        //只有聚合组（1，含根）能挂子组；评价组（2）/引用组（3）是叶子组。
        //聚合组删组不做递归级联（避免一次误删整棵评分树），仍要求子组先清空或移走
        int children = perfGroupDao.countChildren(id);
        if (children > 0) {
            throw new RuntimeException("组「" + exist.getName() + "」下存在 " + children + " 个子组，请先清空或移走");
        }
        //叶子组（环评/共评/引用组）：组内单元/挂接/引用行随组级联删除，但外部依赖必须先拦截。
        //回显源（SHOWUNITS）仅环评组单元可配——共评组该列保存期已强制清空，无需扫描；
        //环评组单元被组外单元设为回显源时（保存期本限同组前排），此处为保险
        List<PerfEunit> ownUnits = PerfGroupType.isEnv(exist.getGrouptype())
                ? perfEunitDao.findByGroup(id) : List.of();
        if (!ownUnits.isEmpty()) {
            Set<String> ownUnitKeys = new java.util.LinkedHashSet<>();
            for (PerfEunit u : ownUnits) {
                ownUnitKeys.add(u.getUnitkey());
            }
            List<String> showBy = new ArrayList<>();
            for (PerfEunit other : perfEunitDao.findAllByProject(exist.getProjectid())) {
                if (id.equals(other.getGroupid()) || StringUtils.isBlank(other.getShowunits())) {
                    continue;
                }
                for (String shownKey : JSON.parseArray(other.getShowunits(), String.class)) {
                    if (ownUnitKeys.contains(shownKey)) {
                        showBy.add(other.getName());
                        break;
                    }
                }
            }
            if (!showBy.isEmpty()) {
                throw new RuntimeException("评价组「" + exist.getName() + "」内的单元被以下单元设为只读回显，"
                        + "请先解除:" + String.join("、", showBy));
            }
        }
        //被他组 REFGROUPS 引用拦截（F4，详设 §七；同项目扫描，单项目量小）
        List<String> refBy = new ArrayList<>();
        for (PerfGroup other : perfGroupDao.findAllByProject(exist.getProjectid())) {
            if (other.getId().equals(id) || StringUtils.isBlank(other.getRefgroups())) {
                continue;
            }
            if (JSON.parseArray(other.getRefgroups(), String.class).contains(exist.getGrpkey())) {
                refBy.add(other.getName());
            }
        }
        if (!refBy.isEmpty()) {
            throw new RuntimeException("组「" + exist.getName() + "」被以下评价组设为只读引用，请先解除:"
                    + String.join("、", refBy));
        }
        //被公式引用拦截（F5，§七）：变量形态 {grp.<本grpkey>.*}，扫描同项目他组 CHILD 公式
        //（指标汇总公式 FORMULAITEM 已下沉单元，其变量面只有 {ind.}/{param.}/{sheet.coef}，不含组坐标）
        String token = "{grp." + exist.getGrpkey() + ".";
        List<String> formulaBy = new ArrayList<>();
        for (PerfGroup other : perfGroupDao.findAllByProject(exist.getProjectid())) {
            if (other.getId().equals(id)) {
                continue;
            }
            if (StringUtils.isNotBlank(other.getFormula()) && other.getFormula().contains(token)) {
                formulaBy.add(other.getName());
            }
        }
        if (!formulaBy.isEmpty()) {
            throw new RuntimeException("组「" + exist.getName() + "」被以下组的公式引用，请先改公式:"
                    + String.join("、", formulaBy));
        }
        //F5 审查修复 M2：被删评价类叶组声明的项目级参数仍被他组公式引用（{param.<key>}）同样拦——
        //否则他组此后任何保存（重校全项目 paramjson）必报"未声明的参数"被卡死。
        //环评组（2）/共评组（4）均可声明 PARAMJSON，故按 isEvalLike 收口
        if (PerfGroupType.isEvalLike(exist.getGrouptype())) {
            Set<String> declared = PerfParamJsonUtils.keys(exist.getParamjson());
            if (!declared.isEmpty()) {
                List<String> paramBy = findGroupsReferencingParams(exist.getProjectid(), id, declared);
                if (!paramBy.isEmpty()) {
                    throw new RuntimeException("组「" + exist.getName() + "」声明的参数仍被以下组的公式引用，"
                            + "请先改公式或移除声明再删组:" + String.join("、", paramBy));
                }
            }
        }
        //叶子组级联删除（2026-11-03 用户拍板：删组不再要求先逐个清空）：
        //挂接指标→评价人单元→引用项目行→组本身→试算组级行，同事务物理删除。
        //组内依赖（同组单元 FORMULAITEM 引本组挂接、同组回显、本组公式引本组单元）随删不拦。
        perfGitemDao.deleteByGroupId(id);
        perfEunitDao.deleteByGroupId(id);
        perfGroupRefprojectDao.deleteByGroupId(id);
        perfGroupDao.deleteById(id);
        //测试数据组级行级联（P3-F6a，详设 §2.3 删组挂点）
        perfTdataGroupDao.deleteByGroupId(id);
        //PUB-2：方案结构写口成功后项目自动回草稿（实体删前已取 projectid）
        pubstateService.touchToDraft(exist.getProjectid());
    }

    /**扫同项目他组 CHILD 公式与全部单元 FORMULAITEM 是否引用任一参数 key（形态 {param.key}）；
     * 本组随删一起消失故不查本组；命中返回"组名/单元名" */
    private List<String> findGroupsReferencingParams(String projectid, String excludeGroupId, Set<String> paramKeys) {
        List<String> hitNames = new ArrayList<>();
        for (String key : paramKeys) {
            String token = "{param." + key + "}";
            for (PerfGroup other : perfGroupDao.findAllByProject(projectid)) {
                if (other.getId().equals(excludeGroupId)) {
                    continue;
                }
                if (StringUtils.isNotBlank(other.getFormula())
                        && other.getFormula().contains(token) && !hitNames.contains(other.getName())) {
                    hitNames.add(other.getName());
                }
            }
            //P4-F0：指标汇总公式下沉到评分单元，参数引用随之下沉
            for (PerfEunit u : perfEunitDao.findAllByProject(projectid)) {
                if (u.getGroupid().equals(excludeGroupId)) {
                    continue;
                }
                if (StringUtils.isNotBlank(u.getFormulaItem())
                        && u.getFormulaItem().contains(token) && !hitNames.contains(u.getName())) {
                    hitNames.add(u.getName());
                }
            }
        }
        return hitNames;
    }

    @Transactional
    @Override
    public void moveGroup(List<String> sourceIds, String targetId) {
        if (sourceIds == null || sourceIds.isEmpty() || StringUtils.isBlank(targetId)) {
            throw new RuntimeException("参数不能为空");
        }
        if ("NONE".equals(targetId)) {
            throw new RuntimeException("根组唯一，不能移到顶级");
        }
        for (String sourceId : sourceIds) {
            PerfGroup node = getExistingGroup(sourceId);
            if ("NONE".equals(node.getParentid())) {
                throw new RuntimeException("根组「" + node.getName() + "」不可移动");
            }
            String oldParentId = node.getParentid();
            PerfGroup target = getExistingGroup(targetId);
            if (!Objects.equals(node.getProjectid(), target.getProjectid())) {
                throw new RuntimeException("不能跨项目移动分组");
            }
            if (sourceId.equals(targetId)) {
                throw new RuntimeException("不能移动到自身下");
            }
            if (!PerfGroupType.AGGREGATE.equals(target.getGrouptype())) {
                throw new RuntimeException("只能移动到聚合组下（环评组/共评组必为叶）:" + target.getName());
            }
            //目标 treecode 包含源 treecode=目标是源子孙（含自身），拒绝移入
            if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                throw new RuntimeException("不能够移动到其子节点下!");
            }
            node.setParentid(targetId);
            node.setSortcode(nextSort(targetId));
            perfGroupDao.update(node);
            //子孙（含自身）TREECODE 按深度升序重建
            List<PerfGroup> sub = perfGroupDao.findSubNodes(sourceId);
            sub.sort(Comparator.comparingInt(g -> g.getTreecode().length()));
            for (PerfGroup g : sub) {
                initTreeCode(g.getId());
            }
            //F5：移动后对新旧父 FORMULA 的"直接子组约束"重校——旧父失去本孩子，
            //其 childaggr=formula 的表达式里若引用本孩子已不再是直接孩子，保存期口径拒绝（§七）
            revalidateParentFormula(oldParentId);
            if (!oldParentId.equals(targetId)) {
                revalidateParentFormula(targetId);
            }
            //PUB-2：移动同项目作用域（跨项目已拦），成功后项目自动回草稿
            pubstateService.touchToDraft(node.getProjectid());
        }
    }

    /** 移动后重校某父组的 CHILDAGGR 公式（用最新直接孩子集；非法整体回滚） */
    private void revalidateParentFormula(String parentId) {
        PerfGroup parent = perfGroupDao.findById(parentId);
        if (parent == null || !"formula".equals(parent.getChildaggr())
                || StringUtils.isBlank(parent.getFormula())) {
            return;
        }
        PerfFormulaUtils.Ctx ctx = buildFormulaCtx(parent, null, PerfFormulaUtils.Scope.CHILD);
        PerfFormulaUtils.checkFormula(parent.getFormula(), PerfFormulaUtils.Scope.CHILD, ctx);
    }

    @Override
    public Map<String, Object> getDesign(String projectId) {
        PerfProject project = getExistingProject(projectId);
        Map<String, Object> design = new LinkedHashMap<>();
        design.put("project", project);
        design.put("groups", perfGroupDao.findAllByProject(projectId));
        //F3 起 units 按项目全量（GROUPID,SORTCODE 排序）
        design.put("units", perfEunitDao.findAllByProject(projectId));
        //F3.5 引用组的引用项目行（GROUPTYPE=3）
        design.put("refs", perfGroupRefprojectDao.findAllByProject(projectId));
        //F4 起 gitems 按项目全量+合并指标 indkey/indname/values（批量 DAO 防 N+1；面板卡片快照，
        //配置抽屉开窗的鲜活比对走 GET /perfgitem/{id}/detail，P2-24）
        design.put("gitems", mergeGitemViews(perfGitemDao.findAllByProject(projectId)));
        return design;
    }

    /** gitems 合并视图：批量取指标与值（两条 IN 查询），按 INDID 分组装配，禁逐 gitem 查询 */
    private List<Map<String, Object>> mergeGitemViews(List<PerfGitem> gitems) {
        if (gitems.isEmpty()) {
            return List.of();
        }
        List<String> indids = gitems.stream().map(PerfGitem::getIndid).distinct().toList();
        Map<String, PerfIndicator> indicatorMap = new HashMap<>();
        for (PerfIndicator ind : perfIndicatorDao.findByIds(indids)) {
            indicatorMap.put(ind.getId(), ind);
        }
        Map<String, List<PerfIvalue>> valueMap = new HashMap<>();
        for (PerfIvalue v : perfIvalueDao.findByIndids(indids)) {
            valueMap.computeIfAbsent(v.getIndid(), k -> new ArrayList<>()).add(v);
        }
        List<Map<String, Object>> views = new ArrayList<>();
        for (PerfGitem item : gitems) {
            views.add(PerfGitemServiceImpl.designView(item, indicatorMap.get(item.getIndid()),
                    valueMap.getOrDefault(item.getIndid(), List.of())));
        }
        return views;
    }

    /*--------------------------------- 内部规则 ---------------------------------*/

    private PerfProject getExistingProject(String projectId) {
        if (StringUtils.isBlank(projectId)) {
            throw new RuntimeException("projectId 不能为空");
        }
        PerfProject project = perfProjectDao.findById(projectId);
        FarmExceptionUtils.throwNullEx(project, I18n.msg("考核项目不存在:?", projectId));
        if ("9".equals(project.getState())) {
            throw new RuntimeException(I18n.msg("考核项目不存在:?", projectId));
        }
        return project;
    }

    private PerfGroup getExistingGroup(String id) {
        PerfGroup group = perfGroupDao.findById(id);
        FarmExceptionUtils.throwNullEx(group, I18n.msg("分组不存在:?", id));
        if ("9".equals(group.getState())) {
            throw new RuntimeException(I18n.msg("分组不存在:?", id));
        }
        return group;
    }

    /**
     * 汇总方式白名单（P2-16，三处汇总位同一套）：weighted_sum 按权重合计（默认）/
     * avg 取平均（下级权重无效）/sum 直接累加（下级分可为负，配合起始分扣减；权重无效）；
     * formula 已随 F5 开放（表达式校验走 checkAggrFormula/checkItemFormula）。
     */
    private String checkAggr(String v, String label) {
        String s = v == null || v.isBlank() ? "weighted_sum" : v.trim();
        if (!Set.of("weighted_sum", "avg", "sum", "formula").contains(s)) {
            throw new RuntimeException(label + "非法（按权重合计/取平均/累加/公式）:" + s);
        }
        return s;
    }

    /**
     * 只读他组引用（F4）：GRPKEY JSON 数组，同项目存在、不含自身、去重保序；空白归一 null。
     * 删组时被本列引用拦截（deleteGroup 扫描）。
     */
    private String checkRefgroups(String raw, PerfGroup self) {
        String v = StringUtils.trimToNull(raw);
        if (v == null) {
            return null;
        }
        List<String> keys;
        try {
            keys = JSON.parseArray(v, String.class);
        } catch (Exception e) {
            throw new RuntimeException("只读引用分组不是合法 JSON 数组");
        }
        if (keys == null || keys.isEmpty()) {
            return null;
        }
        List<String> normalized = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        for (String key : keys) {
            String k = StringUtils.trimToNull(key);
            if (k == null || !seen.add(k)) {
                continue;
            }
            if (k.equals(self.getGrpkey())) {
                throw new RuntimeException("只读引用不能引用本组自身:" + k);
            }
            PerfGroup ref = perfGroupDao.findByProjectAndGrpKey(self.getProjectid(), k);
            if (ref == null) {
                throw new RuntimeException("只读引用的分组在本项目不存在:" + k);
            }
            normalized.add(k);
        }
        return normalized.isEmpty() ? null : JSON.toJSONString(normalized);
    }

    /** 落同父层末位：max(SORTCODE)+1 */
    private int nextSort(String parentId) {
        return perfGroupDao.findByParentid(parentId).stream()
                .map(PerfGroup::getSortcode).filter(Objects::nonNull)
                .mapToInt(Integer::intValue).max().orElse(0) + 1;
    }

    /** 构造 treecode：根=自身ID，子=父treecode+自身ID（根组在项目创建时已同法构造） */
    private void initTreeCode(String id) {
        PerfGroup node = perfGroupDao.findById(id);
        if ("NONE".equals(node.getParentid())) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(perfGroupDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        perfGroupDao.update(node);
    }

    /** 权重校验：null=未配；否则 0~100、≤2 位小数 */
    private BigDecimal checkRatio(BigDecimal val, String label) {
        if (val == null) {
            return null;
        }
        if (val.stripTrailingZeros().scale() > SCORE_SCALE) {
            throw new RuntimeException(label + "小数位不能超过 " + SCORE_SCALE + " 位");
        }
        if (val.compareTo(BigDecimal.ZERO) < 0 || val.compareTo(HUNDRED) > 0) {
            throw new RuntimeException(label + "须在 0~100 之间:" + val);
        }
        return val;
    }

    /** 分数校验：null=不限/缺省；否则 ≥0、≤2 位小数 */
    private BigDecimal checkScore(BigDecimal val, String label) {
        if (val == null) {
            return null;
        }
        if (val.stripTrailingZeros().scale() > SCORE_SCALE) {
            throw new RuntimeException(label + "小数位不能超过 " + SCORE_SCALE + " 位");
        }
        if (val.compareTo(BigDecimal.ZERO) < 0) {
            throw new RuntimeException(label + "不能为负:" + val);
        }
        return val;
    }

    /** R43 下限分校验：null=默认 0；允许负数（扣分业务）；≤2 位；配了上限时不得高于上限 */
    private BigDecimal checkMinScore(BigDecimal val, BigDecimal maxscore) {
        if (val == null) {
            return BigDecimal.ZERO;
        }
        if (val.stripTrailingZeros().scale() > SCORE_SCALE) {
            throw new RuntimeException("组下限分小数位不能超过 " + SCORE_SCALE + " 位");
        }
        if (maxscore != null && val.compareTo(maxscore) > 0) {
            throw new RuntimeException("组下限分不能高于上限分:" + val + ">" + maxscore);
        }
        return val;
    }
}
