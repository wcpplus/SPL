package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.constant.PerfGroupType;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.dao.PerfTtagDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.domain.PerfTtag;
import org.farm2.perf.dto.confirm.ConfirmSchemeView;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.engine.expr.PerfFormulaTracer;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.resolve.PerfRaterResolver;
import org.farm2.perf.service.resolve.RaterResolveResult;
import org.farm2.perf.service.resolve.ResolveContext;
import org.farm2.perf.service.resolve.ResolveContextFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 目标确认知情卡装配器（F1b D-67/D-74）：周期冻结快照 → 只读 {@link ConfirmSchemeView}。
 *
 * <p>纪律与 {@link SchemeViewAssembler} 同源：①结构/评价人/规则一切以 CONFJSON 冻结快照为准，
 * 活表只补 tipHtml/inputtip/validlen/exnames 与目标名称等展示件；②零写入、无 N+1（指标/值/目标/标签/
 * 姓名均批量查）；③匿名单元不吐评价人登录名，统一"匿名评价人"。
 *
 * <p>D-74 目标反推：快照挂接指标 → 活表指标 TARGETID 去重 → 目标 parentId 上溯补全祖先链成森林；
 * 全部指标未挂目标时给空态文案，不报错。
 *
 * @author farm2-perf
 */
@Component
public class ConfirmSchemeAssembler {

    private static final String NONE = "NONE";
    private static final DateTimeFormatter D8 = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final String NO_TARGET_HINT = "本方案指标未关联战略目标";

    private final ConfSnapshotParser snapshotParser;
    private final CycleSchemeAssembler cycleSchemeAssembler;
    private final SchemeSnapshotLoader schemeSnapshotLoader;
    private final ResolveContextFactory resolveContextFactory;
    private final PerfRaterResolver raterResolver;
    private final PerfIndicatorDao indicatorDao;
    private final PerfIvalueDao ivalueDao;
    private final PerfTargetDao targetDao;
    private final PerfTtagDao ttagDao;
    private final PerfScopeResolver scopeResolver;
    private final PerfCycleDao cycleDao;

    public ConfirmSchemeAssembler(ConfSnapshotParser snapshotParser,
                                  CycleSchemeAssembler cycleSchemeAssembler,
                                  SchemeSnapshotLoader schemeSnapshotLoader,
                                  ResolveContextFactory resolveContextFactory,
                                  PerfRaterResolver raterResolver,
                                  PerfIndicatorDao indicatorDao,
                                  PerfIvalueDao ivalueDao,
                                  PerfTargetDao targetDao,
                                  PerfTtagDao ttagDao,
                                  PerfScopeResolver scopeResolver,
                                  PerfCycleDao cycleDao) {
        this.snapshotParser = snapshotParser;
        this.cycleSchemeAssembler = cycleSchemeAssembler;
        this.schemeSnapshotLoader = schemeSnapshotLoader;
        this.resolveContextFactory = resolveContextFactory;
        this.raterResolver = raterResolver;
        this.indicatorDao = indicatorDao;
        this.ivalueDao = ivalueDao;
        this.targetDao = targetDao;
        this.ttagDao = ttagDao;
        this.scopeResolver = scopeResolver;
        this.cycleDao = cycleDao;
    }

    /** 主入口：按考核表装配其知情卡（调用方已做存在性/属主校验） */
    public ConfirmSchemeView assemble(PerfSheet sheet) {
        PerfCycle cycle = cycleDao.findById(sheet.getCycleid());
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在或已删除");
        }
        ConfSnapshot snapshot = snapshotParser.parse(cycle);
        Scheme scheme = cycleSchemeAssembler.assemble(snapshot, Set.of());
        ResolveContext resolveCtx = resolveContextFactory.create(cycle.getId(), snapshot);

        ConfirmSchemeView view = new ConfirmSchemeView();
        view.setHeader(buildHeader(sheet, cycle, snapshot));
        buildTargets(scheme, view);
        view.setSections(buildSections(sheet, scheme, resolveCtx));
        view.setNotices(List.of("评价人名单以正式开窗时的在职情况为准"));
        return view;
    }

    /*--------------------------------- 头部 ---------------------------------*/

    private ConfirmSchemeView.Header buildHeader(PerfSheet sheet, PerfCycle cycle, ConfSnapshot snapshot) {
        ConfirmSchemeView.Header h = new ConfirmSchemeView.Header();
        h.setSheetId(sheet.getId());
        h.setCycleId(cycle.getId());
        h.setCycleName(cycle.getName());
        h.setProjectName(snapshot.getProject() == null ? null : snapshot.getProject().getName());
        h.setBeginDate(cycle.getBegindate());
        h.setEndDate(cycle.getEnddate());
        h.setConfirmDeadline(cycle.getConfirmdeadline());
        if (StringUtils.isNotBlank(cycle.getConfirmdeadline())) {
            try {
                h.setOverdue(LocalDate.parse(cycle.getConfirmdeadline(), D8).isBefore(LocalDate.now()));
            } catch (RuntimeException ignore) {
                h.setOverdue(false);
            }
        }
        h.setObjName(sheet.getObjname());
        h.setMgrKey(sheet.getMgrkey());
        h.setSelfConfirm(sheet.getSelfconfirm());
        h.setSelfConfirmTime(sheet.getSelfconfirmtime());
        h.setMgrConfirm(sheet.getMgrconfirm());
        h.setMgrConfirmTime(sheet.getMgrconfirmtime());
        h.setSstate(sheet.getSstate());
        boolean mgrMode = snapshot.getProject() == null || snapshot.getProject().isNeedMgrConfirm();
        h.setMgrMode(mgrMode);
        if (!NONE.equals(sheet.getMgrkey())) {
            Map<String, String> names = scopeResolver.nameMap(List.of(sheet.getMgrkey()));
            h.setMgrName(names.get(sheet.getMgrkey()));
        }
        return h;
    }

    /*--------------------------------- D-74 目标反推树 ---------------------------------*/

    private void buildTargets(Scheme scheme, ConfirmSchemeView view) {
        List<String> indids = scheme.getGitems() == null ? List.of()
                : scheme.getGitems().stream().map(Scheme.Gitem::getIndid)
                .filter(StringUtils::isNotBlank).distinct().toList();
        if (indids.isEmpty()) {
            view.setTargetHint(NO_TARGET_HINT);
            view.setTargets(List.of());
            return;
        }
        Map<String, PerfIndicator> indMap = new LinkedHashMap<>();
        for (PerfIndicator ind : indicatorDao.findByIds(indids)) {
            indMap.put(ind.getId(), ind);
        }
        Set<String> hitTargetIds = indMap.values().stream()
                .map(PerfIndicator::getTargetid)
                .filter(t -> StringUtils.isNotBlank(t) && !NONE.equals(t))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (hitTargetIds.isEmpty()) {
            view.setTargetHint(NO_TARGET_HINT);
            view.setTargets(List.of());
            return;
        }
        //全量有效目标建 map（量级数百），parentId 上溯补祖先，不依赖 treecode 字符串格式
        Map<String, PerfTarget> all = new LinkedHashMap<>();
        for (PerfTarget t : targetDao.findAllForMap()) {
            all.put(t.getId(), t);
        }
        Set<String> keepIds = new LinkedHashSet<>(hitTargetIds);
        for (String hitId : hitTargetIds) {
            PerfTarget cur = all.get(hitId);
            Set<String> guard = new LinkedHashSet<>();
            while (cur != null && guard.add(cur.getId())
                    && StringUtils.isNotBlank(cur.getParentid()) && !NONE.equals(cur.getParentid())) {
                PerfTarget parent = all.get(cur.getParentid());
                if (parent == null) {
                    break;
                }
                keepIds.add(parent.getId());
                cur = parent;
            }
        }
        Map<String, String> tagNameMap = new LinkedHashMap<>();
        for (PerfTtag tag : ttagDao.findAll()) {
            tagNameMap.put(tag.getTagkey(), tag.getName());
        }
        List<PerfTarget> kept = keepIds.stream().map(all::get)
                .filter(java.util.Objects::nonNull)
                .sorted(Comparator.comparing(PerfTarget::getSortcode,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        Map<String, List<ConfirmSchemeView.TargetNode>> childrenByParent = new LinkedHashMap<>();
        Map<String, ConfirmSchemeView.TargetNode> nodeMap = new LinkedHashMap<>();
        for (PerfTarget t : kept) {
            nodeMap.put(t.getId(), toTargetNode(t, tagNameMap));
        }
        List<ConfirmSchemeView.TargetNode> roots = new ArrayList<>();
        for (PerfTarget t : kept) {
            ConfirmSchemeView.TargetNode node = nodeMap.get(t.getId());
            String parent = t.getParentid();
            if (StringUtils.isBlank(parent) || NONE.equals(parent) || !nodeMap.containsKey(parent)) {
                roots.add(node);
            } else {
                childrenByParent.computeIfAbsent(parent, k -> new ArrayList<>()).add(node);
            }
        }
        for (Map.Entry<String, List<ConfirmSchemeView.TargetNode>> e : childrenByParent.entrySet()) {
            ConfirmSchemeView.TargetNode parent = nodeMap.get(e.getKey());
            if (parent != null) {
                parent.setChildren(e.getValue());
            }
        }
        view.setTargets(roots);
    }

    private ConfirmSchemeView.TargetNode toTargetNode(PerfTarget t, Map<String, String> tagNameMap) {
        ConfirmSchemeView.TargetNode node = new ConfirmSchemeView.TargetNode();
        node.setId(t.getId());
        node.setName(t.getName());
        node.setTgtlevel(t.getTgtlevel());
        node.setParentId(t.getParentid());
        if (StringUtils.isNotBlank(t.getTags())) {
            node.setTags(Arrays.stream(t.getTags().split(","))
                    .map(String::trim).filter(StringUtils::isNotBlank)
                    .map(k -> tagNameMap.getOrDefault(k, k))
                    .toList());
        } else {
            node.setTags(List.of());
        }
        node.setChildren(new ArrayList<>());
        return node;
    }

    /*--------------------------------- 评价组/单元/指标 ---------------------------------*/

    /**
     * 装配分区树（2026-11-15 树形改版）：保留快照聚合组/评价类叶组两层结构，按 parentId 组树。
     * 环评组（2）展开评价单元与过滤后的指标；共评组（4）直接挂指标，评价人转为指标/值的编辑授权标签。
     * 无聚合层（评价类叶组父即根）时退化为叶组平铺列表，老快照形状自然兼容。
     */
    private List<ConfirmSchemeView.GroupNode> buildSections(PerfSheet sheet, Scheme scheme,
                                                            ResolveContext resolveCtx) {
        if (scheme.getGroups() == null) {
            return List.of();
        }
        //一次性收集评价人登录名，末尾批量转姓名，避免逐单元查询
        Set<String> raterKeys = new LinkedHashSet<>();
        List<Scheme.Unit> unitsAll = new ArrayList<>();
        Map<String, ConfirmSchemeView.RaterView> raterViewByUnit = new LinkedHashMap<>();
        if (scheme.getUnits() != null) {
            for (Scheme.Unit unit : scheme.getUnits()) {
                RaterResolveResult rr = raterResolver.resolve(unit, sheet, resolveCtx);
                raterViewByUnit.put(unit.getId(), toRaterView(unit, rr));
                if (rr.getAction() == RaterResolveResult.Action.BUILD) {
                    raterKeys.addAll(rr.getRaterKeys());
                }
                unitsAll.add(unit);
            }
        }
        Map<String, String> nameMap = scopeResolver.nameMap(raterKeys);
        //与评分窗共用 RATABLEJSON 解析口径：单元缺省=全值可填；挂接缺键=该挂接全值可填；空集=只看不填
        Map<String, Map<String, Set<String>>> universe = schemeSnapshotLoader.buildUniverse(scheme);

        //全量组建节点；环评组与共评组统一填充单元/指标内容，避免共评组只剩组名
        Map<String, ConfirmSchemeView.GroupNode> nodeMap = new LinkedHashMap<>();
        for (Scheme.Group group : scheme.getGroups()) {
            ConfirmSchemeView.GroupNode node = new ConfirmSchemeView.GroupNode();
            node.setGroupId(group.getId());
            node.setGroupName(group.getName());
            node.setGrouptype(group.getGrouptype());
            node.setParentId(group.getParentId());
            node.setSortcode(group.getSortcode());
            node.setWeight(group.getWeight());
            node.setChildAggrText(aggrText(group.getChildaggr()));
            node.setFormula(group.getFormula());
            if (PerfGroupType.isEvalLike(group.getGrouptype())) {
                //组级指标完整定义只装配一次，避免逐单元重复查库；各单元拿到按填写模式过滤后的副本
                List<ConfirmSchemeView.GitemBlock> groupGitems = buildGitems(scheme, group.getId());
                List<ConfirmSchemeView.UnitBlock> unitBlocks = new ArrayList<>();
                for (Scheme.Unit unit : unitsInGroup(unitsAll, group.getId())) {
                    ConfirmSchemeView.UnitBlock ub = new ConfirmSchemeView.UnitBlock();
                    ub.setUnitId(unit.getId());
                    ub.setUnitName(unit.getName());
                    ub.setEvaltype(unit.getEvaltype());
                    ub.setEvaltypeText(evaltypeText(unit.getEvaltype()));
                    ub.setWeight(unit.getWeight());
                    ub.setUnitAggrText(aggrText(unit.getUnitaggr()));
                    ub.setItemAggrText(aggrText(unit.getItemagg()));
                    ub.setAnonymous(unit.getAnonymous());
                    ub.setFailsafeText(failsafeText(unit.getFailsafe()));
                    ConfirmSchemeView.RaterView rv = raterViewByUnit.get(unit.getId());
                    fillRaterNames(rv, nameMap);
                    ub.setRater(rv);
                    ub.setGitems(filterGitemsForUnit(groupGitems, universe.get(unit.getId())));
                    unitBlocks.add(ub);
                }
                if (PerfGroupType.isShared(group.getGrouptype())) {
                    //共评没有评价人票分/单元分层级：直接挂指标，评价人仅保留指标与值级编辑授权标签
                    node.setGitems(mergeSharedGitems(groupGitems, unitBlocks));
                } else {
                    node.setUnits(unitBlocks);
                }
            }
            nodeMap.put(group.getId(), node);
        }
        //按 parentId 组树；父缺失/为 NONE 的作根，排序统一按 sortcode
        List<ConfirmSchemeView.GroupNode> roots = new ArrayList<>();
        for (Scheme.Group group : scheme.getGroups()) {
            ConfirmSchemeView.GroupNode node = nodeMap.get(group.getId());
            String parent = group.getParentId();
            if (StringUtils.isBlank(parent) || NONE.equals(parent) || !nodeMap.containsKey(parent)) {
                roots.add(node);
            } else {
                ConfirmSchemeView.GroupNode parentNode = nodeMap.get(parent);
                if (parentNode.getChildren() == null) {
                    parentNode.setChildren(new ArrayList<>());
                }
                parentNode.getChildren().add(node);
            }
        }
        sortGroupNodes(roots);
        return roots;
    }

    /** 分区树递归排序：每层按 sortcode（null 沉底） */
    private void sortGroupNodes(List<ConfirmSchemeView.GroupNode> nodes) {
        if (nodes == null) {
            return;
        }
        nodes.sort(Comparator.comparing(ConfirmSchemeView.GroupNode::getSortcode,
                Comparator.nullsLast(Comparator.naturalOrder())));
        for (ConfirmSchemeView.GroupNode n : nodes) {
            sortGroupNodes(n.getChildren());
        }
    }

    private List<Scheme.Unit> unitsInGroup(List<Scheme.Unit> all, String groupId) {
        return all.stream().filter(u -> groupId.equals(u.getGroupId()))
                .sorted(Comparator.comparing(Scheme.Unit::getSortcode,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    private List<ConfirmSchemeView.GitemBlock> buildGitems(Scheme scheme, String groupId) {
        List<Scheme.Gitem> gitems = scheme.getGitemsByGroup() == null
                ? List.of() : scheme.getGitemsByGroup().getOrDefault(groupId, List.of());
        if (gitems.isEmpty()) {
            return List.of();
        }
        List<Scheme.Gitem> ordered = new ArrayList<>(gitems);
        ordered.sort(Comparator.comparing(Scheme.Gitem::getSortcode,
                Comparator.nullsLast(Comparator.naturalOrder())));
        List<String> indids = ordered.stream().map(Scheme.Gitem::getIndid)
                .filter(StringUtils::isNotBlank).distinct().toList();
        Map<String, PerfIndicator> indicatorMap = new LinkedHashMap<>();
        indicatorDao.findByIds(indids).forEach(i -> indicatorMap.put(i.getId(), i));
        Map<String, PerfIvalue> ivalueMap = new LinkedHashMap<>();
        for (PerfIvalue v : ivalueDao.findByIndids(indids)) {
            ivalueMap.put(v.getIndid() + "|" + v.getValuekey(), v);
        }
        List<ConfirmSchemeView.GitemBlock> out = new ArrayList<>();
        for (Scheme.Gitem g : ordered) {
            ConfirmSchemeView.GitemBlock gb = new ConfirmSchemeView.GitemBlock();
            gb.setGitemId(g.getId());
            gb.setIndkey(g.getIndkey());
            gb.setIndname(g.getIndname());
            PerfIndicator live = indicatorMap.get(g.getIndid());
            gb.setTipHtml(live == null ? null : blankToNull(live.getContent()));
            gb.setWeight(g.getWeight());
            gb.setDynamicadd(g.getDynamicadd());
            gb.setValues(buildValues(g, ivalueMap));
            gb.setRule(buildRule(g, scheme));
            out.add(gb);
        }
        return out;
    }

    /** 共评组按指标聚合各通道的填写授权：指标行 editors=参与人，值行 editors=该值实际可填人 */
    private List<ConfirmSchemeView.GitemBlock> mergeSharedGitems(
            List<ConfirmSchemeView.GitemBlock> source, List<ConfirmSchemeView.UnitBlock> units) {
        List<ConfirmSchemeView.GitemBlock> out = new ArrayList<>();
        for (ConfirmSchemeView.GitemBlock full : source) {
            ConfirmSchemeView.GitemBlock copy = copyGitemBase(full);
            LinkedHashSet<String> itemEditors = new LinkedHashSet<>();
            Map<String, List<String>> editorsByValue = new LinkedHashMap<>();
            for (ConfirmSchemeView.UnitBlock unit : units) {
                ConfirmSchemeView.GitemBlock filtered = unit.getGitems() == null ? null
                        : unit.getGitems().stream()
                        .filter(g -> full.getGitemId().equals(g.getGitemId())).findFirst().orElse(null);
                if (filtered == null || filtered.getValues() == null || filtered.getValues().isEmpty()) {
                    continue;
                }
                //F7-S4：7 型数据提取通道的编辑授权统一标"系统采集"，人工通道才显示单元名
                String editor = "7".equals(unit.getEvaltype())
                        ? org.farm2.perf.constant.PerfSharedSource.SYSTEM_MARK_NAME
                        : StringUtils.defaultIfBlank(unit.getUnitName(), unit.getUnitId());
                itemEditors.add(editor);
                for (ConfirmSchemeView.ValueBlock value : filtered.getValues()) {
                    editorsByValue.computeIfAbsent(value.getValuekey(), k -> new ArrayList<>()).add(editor);
                }
            }
            copy.setEditors(new ArrayList<>(itemEditors));
            List<ConfirmSchemeView.ValueBlock> values = full.getValues() == null ? List.of() : full.getValues();
            copy.setValues(values.stream().map(value -> {
                ConfirmSchemeView.ValueBlock valueCopy = copyValue(value);
                valueCopy.setEditors(editorsByValue.getOrDefault(value.getValuekey(), List.of()));
                return valueCopy;
            }).toList());
            out.add(copy);
        }
        return out;
    }

    private ConfirmSchemeView.GitemBlock copyGitemBase(ConfirmSchemeView.GitemBlock source) {
        ConfirmSchemeView.GitemBlock copy = new ConfirmSchemeView.GitemBlock();
        copy.setGitemId(source.getGitemId());
        copy.setIndkey(source.getIndkey());
        copy.setIndname(source.getIndname());
        copy.setTipHtml(source.getTipHtml());
        copy.setWeight(source.getWeight());
        copy.setDynamicadd(source.getDynamicadd());
        copy.setRule(source.getRule());
        copy.setEditors(source.getEditors());
        return copy;
    }

    private ConfirmSchemeView.ValueBlock copyValue(ConfirmSchemeView.ValueBlock source) {
        ConfirmSchemeView.ValueBlock copy = new ConfirmSchemeView.ValueBlock();
        copy.setValuekey(source.getValuekey());
        copy.setName(source.getName());
        copy.setValuetype(source.getValuetype());
        copy.setValuetypeText(source.getValuetypeText());
        copy.setAssist(source.isAssist());
        copy.setUnit(source.getUnit());
        copy.setScale(source.getScale());
        copy.setMinval(source.getMinval());
        copy.setMaxval(source.getMaxval());
        copy.setInputtip(source.getInputtip());
        copy.setValidlen(source.getValidlen());
        copy.setExnames(source.getExnames());
        copy.setOptions(source.getOptions());
        copy.setEditors(source.getEditors());
        return copy;
    }

    /**
     * 知情卡按当前评价单元的“填写”白名单收窄值定义。
     * unitUniverse=null 或挂接键缺失=该挂接全值可填；键存在但集合为空=本单元只看不填。
     * 每个单元使用独立 GitemBlock，防止过滤其中一个单元时污染同组其他单元。
     */
    private List<ConfirmSchemeView.GitemBlock> filterGitemsForUnit(
            List<ConfirmSchemeView.GitemBlock> source, Map<String, Set<String>> unitUniverse) {
        List<ConfirmSchemeView.GitemBlock> out = new ArrayList<>();
        for (ConfirmSchemeView.GitemBlock full : source) {
            ConfirmSchemeView.GitemBlock copy = copyGitemBase(full);
            Set<String> allowed = unitUniverse == null ? null : unitUniverse.get(full.getGitemId());
            List<ConfirmSchemeView.ValueBlock> values = full.getValues() == null ? List.of() : full.getValues();
            copy.setValues(allowed == null ? values
                    : values.stream().filter(v -> allowed.contains(v.getValuekey())).toList());
            out.add(copy);
        }
        return out;
    }

    private List<ConfirmSchemeView.ValueBlock> buildValues(Scheme.Gitem g, Map<String, PerfIvalue> ivalueMap) {
        if (g.getValues() == null) {
            return List.of();
        }
        List<ConfirmSchemeView.ValueBlock> out = new ArrayList<>();
        for (Scheme.ValueDef def : g.getValues()) {
            ConfirmSchemeView.ValueBlock vb = new ConfirmSchemeView.ValueBlock();
            vb.setValuekey(def.getValuekey());
            vb.setName(def.getName());
            vb.setValuetype(def.getValuetype());
            vb.setValuetypeText(valuetypeText(def.getValuetype()));
            vb.setAssist(def.isAssist());
            vb.setUnit(def.getUnit());
            vb.setScale(def.getScale());
            vb.setMinval(def.getMinval());
            vb.setMaxval(def.getMaxval());
            if (def.getOptions() != null) {
                vb.setOptions(def.getOptions().stream().map(o -> {
                    ConfirmSchemeView.OptionBlock ob = new ConfirmSchemeView.OptionBlock();
                    ob.setLabel(o.getLabel());
                    ob.setValue(o.getValue());
                    ob.setScore(o.getScore());
                    return ob;
                }).toList());
            } else {
                vb.setOptions(List.of());
            }
            PerfIvalue live = ivalueMap.get(g.getIndid() + "|" + def.getValuekey());
            if (live != null) {
                vb.setInputtip(live.getInputtip());
                vb.setValidlen(live.getValidlen());
                vb.setExnames(live.getExnames());
            }
            out.add(vb);
        }
        return out;
    }

    /** 公式与真实执行顺序一致：挂接覆盖优先，其次快照内指标库公式；动态行聚合另列 */
    private ConfirmSchemeView.RuleBlock buildRule(Scheme.Gitem g, Scheme scheme) {
        ConfirmSchemeView.RuleBlock rule = new ConfirmSchemeView.RuleBlock();
        rule.setMapJson(g.getMapjson());
        rule.setVeto(g.getVeto());
        rule.setVetoJson(g.getVetojson());
        String override = StringUtils.trimToNull(g.getScoreFormulaOverride());
        String base = g.getIndicator() == null ? null : StringUtils.trimToNull(g.getIndicator().getScoreformula());
        String formula = override != null ? override : base;
        rule.setScoreFormula(translateFormula(formula, scheme, g));
        rule.setScoreFormulaSource(override != null ? "挂接覆盖" : base != null ? "指标库" : null);
        if (formula == null) {
            rule.setDefaultScoreText(isExprAggr(g.getAggrfunc())
                    ? "动态行聚合结果直接作为指标得分"
                    : "按单值直接计分（数字取录入值，选项取档分）");
        }
        rule.setDynamicAggrText(dynamicAggrText(g, scheme));
        return rule;
    }

    private boolean isExprAggr(String raw) {
        if (StringUtils.isBlank(raw) || !raw.trim().startsWith("{")) {
            return false;
        }
        try {
            return "expr".equals(JSON.parseObject(raw).getString("fn"));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private String dynamicAggrText(Scheme.Gitem g, Scheme scheme) {
        if (!"1".equals(g.getDynamicadd())) {
            return null;
        }
        String raw = StringUtils.trimToEmpty(g.getAggrfunc());
        if (raw.isEmpty()) {
            return "未配置动态行聚合方式";
        }
        String bare = switch (raw) {
            case "sum" -> "各行数值分别累加";
            case "avg" -> "各行数值分别求平均";
            case "max" -> "各行数值分别取最大值";
            case "min" -> "各行数值分别取最小值";
            default -> null;
        };
        if (bare != null) {
            return bare;
        }
        try {
            JSONObject conf = JSON.parseObject(raw);
            if ("expr".equals(conf.getString("fn"))) {
                return "逐行计算 " + translateFormula(conf.getString("tpl"), scheme, g)
                        + "，再对各行结果" + aggrAction(conf.getString("aggr"));
            }
        } catch (RuntimeException ignore) {
            //启动校验已拦截坏配置；历史异常快照按可读兜底展示，不影响知情卡其他内容
        }
        return "自定义动态行聚合（配置无法解析）";
    }

    private String aggrAction(String fn) {
        return switch (StringUtils.defaultString(fn)) {
            case "avg" -> "求平均";
            case "max" -> "取最大值";
            case "min" -> "取最小值";
            default -> "累加";
        };
    }

    /** 复用公式扫描器做“坐标→中文标题”绑定；异常/未知坐标保留原文，不伪装成未出分 */
    private String translateFormula(String formula, Scheme scheme, Scheme.Gitem current) {
        if (StringUtils.isBlank(formula)) {
            return null;
        }
        String translated = PerfFormulaTracer.bind(formula, formulaLabelEnv(scheme, current));
        return translated.contains(PerfFormulaTracer.MISSING) ? formula : translated;
    }

    private Map<String, Object> formulaLabelEnv(Scheme scheme, Scheme.Gitem current) {
        Map<String, Object> root = new LinkedHashMap<>();
        Map<String, Object> items = new LinkedHashMap<>();
        Map<String, Object> itemScores = new LinkedHashMap<>();
        Map<String, Object> itemWeights = new LinkedHashMap<>();
        for (Scheme.Gitem g : scheme.getGitems() == null ? List.<Scheme.Gitem>of() : scheme.getGitems()) {
            String indTitle = indicatorTitle(g);
            items.put(g.getIndkey(), valueLabels(g, indTitle + " · "));
            itemScores.put(g.getIndkey(), "【" + indTitle + " · 得分】");
            itemWeights.put(g.getIndkey(), "【" + indTitle + " · 权重】");
        }
        root.put("grp", Map.of("unit", Map.of("item", items)));
        root.put("ind", itemScores);
        root.put("weight", itemWeights);
        //③得分公式与④票内公式都引用同一组指标值标题；val 与 grp.unit.item 形状同构
        root.put("val", items);
        root.put("row", valueLabels(current, "当前行 · "));
        root.put("rows", rowAggregateLabels(current, "全部行 · "));

        Map<String, Object> echo = new LinkedHashMap<>(valueLabels(current, "前排评价 · "));
        echo.put("rows", rowAggregateLabels(current, "前排全部行 · "));
        for (Scheme.Unit unit : scheme.getUnits() == null ? List.<Scheme.Unit>of() : scheme.getUnits()) {
            if (!StringUtils.equals(current.getGroupId(), unit.getGroupId())
                    || StringUtils.isBlank(unit.getUnitkey())) {
                continue;
            }
            String unitTitle = StringUtils.defaultIfBlank(unit.getName(), unit.getUnitkey());
            Map<String, Object> unitLabels = valueLabels(current, unitTitle + " · ");
            unitLabels.put("rows", rowAggregateLabels(current, unitTitle + "全部行 · "));
            echo.put(unit.getUnitkey(), unitLabels);
        }
        root.put("echo", echo);

        Map<String, Object> params = new LinkedHashMap<>();
        for (Scheme.ParamDef def : scheme.getParamDefs() == null ? List.<Scheme.ParamDef>of() : scheme.getParamDefs()) {
            if (StringUtils.isNotBlank(def.getKey())) {
                params.put(def.getKey(), "【考核参数 · " + def.getKey() + "】");
            }
        }
        root.put("param", params);
        root.put("sheet", Map.of("coef", "【负荷与价值系数】"));
        return root;
    }

    /** 值坐标及三级目标属性统一中文化；前缀可区分当前行/指标/前排评价人 */
    private Map<String, Object> valueLabels(Scheme.Gitem g, String prefix) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Scheme.ValueDef value : g.getValues() == null ? List.<Scheme.ValueDef>of() : g.getValues()) {
            String title = StringUtils.defaultIfBlank(value.getName(), value.getValuekey());
            out.put(value.getValuekey(), "【" + prefix + title + "】");
            out.put(value.getValuekey() + ".targetval", "【" + prefix + title + " · 目标值】");
            out.put(value.getValuekey() + ".baseval", "【" + prefix + title + " · 底线值】");
            out.put(value.getValuekey() + ".stretchval", "【" + prefix + title + " · 挑战值】");
        }
        return out;
    }

    private Map<String, Object> rowAggregateLabels(Scheme.Gitem g, String prefix) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Scheme.ValueDef value : g.getValues() == null ? List.<Scheme.ValueDef>of() : g.getValues()) {
            String title = StringUtils.defaultIfBlank(value.getName(), value.getValuekey());
            out.put(value.getValuekey(), Map.of(
                    "sum", "【" + prefix + title + " · 累加】",
                    "avg", "【" + prefix + title + " · 平均】",
                    "max", "【" + prefix + title + " · 最大值】",
                    "min", "【" + prefix + title + " · 最小值】"));
        }
        return out;
    }

    private String indicatorTitle(Scheme.Gitem g) {
        return StringUtils.defaultIfBlank(g.getIndname(),
                StringUtils.defaultIfBlank(g.getIndkey(), "未命名指标"));
    }

    /*--------------------------------- 评价人 ---------------------------------*/

    private ConfirmSchemeView.RaterView toRaterView(Scheme.Unit unit, RaterResolveResult rr) {
        ConfirmSchemeView.RaterView rv = new ConfirmSchemeView.RaterView();
        String evaltype = unit.getEvaltype();
        rv.setLiveResolution(!"6".equals(evaltype));//6 型走冻结名单，其余为开窗活体解析
        switch (rr.getAction()) {
            case EXTRACT -> {
                rv.setStatus("EXTRACT");
                rv.setNames(List.of());
                rv.setDisplayText("数据自动提取，无人工评价人");
            }
            case SKIP -> {
                rv.setStatus("SKIP");
                rv.setNames(List.of());
                rv.setFailText(rr.getReason());
                rv.setDisplayText("本单元跳过评价" + (rr.getReason() == null ? "" : "：" + rr.getReason()));
            }
            case MANUAL -> {
                rv.setStatus("MANUAL");
                rv.setNames(List.of());
                rv.setFailText(rr.getReason());
                rv.setDisplayText("转人工处理，待管理员指派" + (rr.getReason() == null ? "" : "：" + rr.getReason()));
            }
            default -> {
                rv.setStatus("BUILD");
                boolean anonymous = "1".equals(unit.getAnonymous());
                if (anonymous) {
                    rv.setNames(List.of());
                    rv.setDisplayText(PerfAnonymizer.ANONYMOUS_LABEL);
                } else if (rr.getRaterKeys().isEmpty() && "6".equals(evaltype)) {
                    rv.setNames(List.of());
                    rv.setDisplayText("待 HR 圈定后确定");
                } else {
                    //实名 BUILD：先存登录名，装配末尾经 fillRaterNames 统一转姓名
                    rv.setNames(new ArrayList<>(rr.getRaterKeys()));
                    rv.setDisplayText(null);
                }
            }
        }
        return rv;
    }

    private void fillRaterNames(ConfirmSchemeView.RaterView rv, Map<String, String> nameMap) {
        if (rv == null || !"BUILD".equals(rv.getStatus()) || rv.getDisplayText() != null) {
            return;//匿名/待圈定/失败态已有文案，不回填实名
        }
        //实名 BUILD：names 暂存登录名，统一映射为姓名，查不到回退登录名本身
        rv.setNames(rv.getNames().stream()
                .map(k -> nameMap.getOrDefault(k, k))
                .toList());
    }

    /*--------------------------------- 字典映射 ---------------------------------*/

    private String evaltypeText(String code) {
        return switch (StringUtils.defaultString(code)) {
            case "1" -> "本人评价";
            case "2" -> "直属上级评价";
            case "3" -> "汇报链岗位评价";
            case "4" -> "汇报链职务评价";
            case "5" -> "指定人评价";
            case "6" -> "360 评价组";
            case "7" -> "数据提取";
            default -> "未知类型(" + code + ")";
        };
    }

    private String valuetypeText(String code) {
        return switch (StringUtils.defaultString(code)) {
            case "3" -> "数字";
            case "11" -> "单选";
            case "1" -> "文本";
            case "2" -> "长文本";
            case "4" -> "日期";
            case "7" -> "附件";
            default -> code;
        };
    }

    private String failsafeText(String code) {
        return switch (StringUtils.defaultString(code)) {
            case "1" -> "跳过该单元";
            case "2" -> "回退直属上级";
            case "3" -> "转人工处理";
            default -> code;
        };
    }

    private String aggrText(String code) {
        return switch (StringUtils.defaultString(code)) {
            case "weighted_sum" -> "加权求和";
            case "avg" -> "平均";
            case "sum" -> "累加";
            case "trimmean" -> "截尾平均";
            case "median" -> "中位数";
            case "count_ratio" -> "计数占比";
            case "formula" -> "自定义公式";
            default -> StringUtils.isBlank(code) ? null : code;
        };
    }

    /**
     * 富文本空态归一：编辑器常产出 &lt;p&gt;&lt;/p&gt;、&lt;p&gt;&lt;br&gt;&lt;/p&gt; 等无文字内容，
     * 去标签和空白后为空则返回 null，避免前端展示空的"指标说明"分区。
     */
    private String blankToNull(String html) {
        if (StringUtils.isBlank(html)) {
            return null;
        }
        String text = html.replaceAll("(?is)<[^>]+>", "").replaceAll("&nbsp;", "");
        return text.isBlank() ? null : html;
    }
}
