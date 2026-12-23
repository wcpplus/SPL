package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.dto.extract.PerfExtractConfig;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 算分方案快照装载器（P3 §2.1 装配复用件，F6a 落地）：DAO→{@link Scheme}。
 * 测试卡运算与 P4 CONFJSON 装配共用本类；全项目装载（组树/单元/挂接/引用行/参数声明）。
 * ratablejson→可评宇宙的解析也归本类（TicketNormalizer 契约：零 JSON 依赖）。
 *
 * @author farm2-perf
 */
@Component
public class SchemeSnapshotLoader {

    @Autowired
    private PerfProjectDao perfProjectDao;
    @Autowired
    private PerfGroupDao perfGroupDao;
    @Autowired
    private PerfEunitDao perfEunitDao;
    @Autowired
    private PerfGitemDao perfGitemDao;
    @Autowired
    private PerfIndicatorDao perfIndicatorDao;
    @Autowired
    private PerfIvalueDao perfIvalueDao;
    @Autowired
    private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Autowired
    private PerfRaterGroupDao perfRaterGroupDao;

    /**
     * 周期快照装配（P4-F1-4，详设 §1.3/§5.4）：CONFJSON v4 专用入口。
     * 形状同 {@link #load}，无 skipped 单元；区别仅在语义（供 {@code PerfConfJsonAssembler} 委托），
     * load() 形状保持不变（试算链路共用件）。
     */
    public Scheme loadCycleScheme(String projectId) {
        return load(projectId, Set.of());
    }

    /** 装配全项目 Scheme（skippedUnitIds 物化进 Unit.skipped；refs.resolvedScores 留空由装配器按人填） */
    public Scheme load(String projectId, Set<String> skippedUnitIds) {
        PerfProject project = perfProjectDao.findById(projectId);
        if (project == null || "9".equals(project.getState())) {
            throw new RuntimeException("考核项目不存在:" + projectId);
        }
        Scheme scheme = new Scheme();
        scheme.setProjectId(project.getId());
        scheme.setProkey(project.getProkey());
        scheme.setNoGrade("1".equals(project.getNograde()));
        scheme.setGradeJson(project.getGradejson());
        scheme.setGroups(loadGroups(projectId));
        scheme.setUnits(loadUnits(projectId, skippedUnitIds));
        scheme.setGitems(loadGitems(projectId));
        scheme.setRefs(loadRefs(projectId));
        scheme.setParamDefs(loadParamDefs(scheme.getGroups()));
        scheme.ensureIndexes();
        return scheme;
    }

    private List<Scheme.Group> loadGroups(String projectId) {
        List<Scheme.Group> out = new ArrayList<>();
        for (PerfGroup g : perfGroupDao.findAllByProject(projectId)) {
            Scheme.Group s = new Scheme.Group();
            s.setId(g.getId());
            s.setGrpkey(g.getGrpkey());
            s.setName(g.getName());
            s.setGrouptype(g.getGrouptype());
            s.setParentId(g.getParentid());
            s.setTreecode(g.getTreecode());
            s.setSortcode(g.getSortcode());
            s.setWeight(g.getWeight());
            s.setMaxscore(g.getMaxscore());
            s.setMinscore(g.getMinscore());
            s.setInitscore(g.getInitscore());
            s.setChildaggr(g.getChildaggr());
            s.setFormula(g.getFormula());
            //R5 加减分双线封顶（F3）：NULL=不限
            s.setCapPlus(g.getCapplus());
            s.setCapMinus(g.getCapminus());
            //F2c-2：REFGROUPS 进快照（组边窗口依赖软提醒的冻结数据源）
            s.setRefGroups(StringUtils.isBlank(g.getRefgroups())
                    ? List.of() : JSON.parseArray(g.getRefgroups(), String.class));
            out.add(s);
        }
        return out;
    }

    private List<Scheme.Unit> loadUnits(String projectId, Set<String> skippedUnitIds) {
        Set<String> skipped = skippedUnitIds == null ? Set.of() : skippedUnitIds;
        //P4-F1：人数下限从 6 型引用的 360 组回填（一次查询建映射，下限闸生效的唯一通道）
        Map<String, Integer> minRaterByGroup = new HashMap<>();
        for (PerfRaterGroup rg : perfRaterGroupDao.findByProject(projectId)) {
            minRaterByGroup.put(rg.getId(), rg.getMinrater());
        }
        List<Scheme.Unit> out = new ArrayList<>();
        for (PerfEunit u : perfEunitDao.findAllByProject(projectId)) {
            Scheme.Unit s = new Scheme.Unit();
            s.setId(u.getId());
            s.setGroupId(u.getGroupid());
            s.setUnitkey(u.getUnitkey());
            s.setName(u.getName());
            s.setSortcode(u.getSortcode());
            s.setWeight(u.getWeight());
            s.setUnitaggr(u.getUnitaggr());
            s.setItemagg(u.getItemagg());
            s.setFormulaItem(u.getFormulaItem());
            if ("6".equals(u.getEvaltype())) {
                s.setMinrater(minRaterByGroup.get(PerfEvalRefUtils.raterGroupIdOf(u.getEvalref())));
            }
            s.setRatablejson(u.getRatablejson());
            //P4-F1-4：CONFJSON v4 运行期四字段（试算不读，周期开窗解析依赖，详设 §5.4 S1）
            s.setEvaltype(u.getEvaltype());
            s.setEvalref(u.getEvalref());
            s.setFailsafe(u.getFailsafe());
            s.setAnonymous(u.getAnonymous());
            //P4-echo：回显源名单+回显字段+锁行（多源回显；Normalizer 据此装配 echoRows）
            s.setShowUnits(StringUtils.isBlank(u.getShowunits())
                    ? List.of() : JSON.parseArray(u.getShowunits(), String.class));
            s.setShowValues(parseValueKeyJson(u.getShowvaluejson()));
            s.setShowRowLock("1".equals(u.getShowrowlock()));
            s.setSkipped(skipped.contains(u.getId()));
            out.add(s);
        }
        return out;
    }

    /** 挂接+指标/值定义批量合并（两条 IN 查询防 N+1，对齐 /design mergeGitemViews 口径） */
    private List<Scheme.Gitem> loadGitems(String projectId) {
        List<PerfGitem> items = perfGitemDao.findAllByProject(projectId);
        if (items.isEmpty()) {
            return List.of();
        }
        List<String> indids = items.stream().map(PerfGitem::getIndid).distinct().toList();
        Map<String, PerfIndicator> indicatorMap = new HashMap<>();
        for (PerfIndicator ind : perfIndicatorDao.findByIds(indids)) {
            indicatorMap.put(ind.getId(), ind);
        }
        Map<String, List<PerfIvalue>> valueMap = new HashMap<>();
        for (PerfIvalue v : perfIvalueDao.findByIndids(indids)) {
            valueMap.computeIfAbsent(v.getIndid(), k -> new ArrayList<>()).add(v);
        }
        List<Scheme.Gitem> out = new ArrayList<>();
        for (PerfGitem item : items) {
            Scheme.Gitem s = new Scheme.Gitem();
            s.setId(item.getId());
            s.setGroupId(item.getGroupid());
            s.setIndid(item.getIndid());
            s.setSortcode(item.getSortcode());
            s.setWeight(item.getWeight());
            s.setDynamicadd(item.getDynamicadd());
            s.setAggrfunc(item.getAggrfunc());
            s.setTargetjson(item.getTargetjson());
            s.setMapjson(item.getMapjson());
            s.setVeto(item.getVeto());
            s.setVetojson(item.getVetojson());
            s.setScoreFormulaOverride(item.getScoreformula());
            PerfIndicator ind = indicatorMap.get(item.getIndid());
            if (ind != null) {
                s.setIndkey(ind.getIndkey());
                s.setIndname(ind.getName());
                Scheme.Indicator si = new Scheme.Indicator();
                si.setIndid(ind.getId());
                si.setIndkey(ind.getIndkey());
                si.setScoreformula(ind.getScoreformula());
                s.setIndicator(si);
            }
            s.setValues(loadValues(valueMap.getOrDefault(item.getIndid(), List.of())));
            out.add(s);
        }
        return out;
    }

    private List<Scheme.ValueDef> loadValues(List<PerfIvalue> values) {
        List<Scheme.ValueDef> out = new ArrayList<>();
        for (PerfIvalue v : values) {
            Scheme.ValueDef s = new Scheme.ValueDef();
            s.setValuekey(v.getValuekey());
            s.setName(v.getName());
            s.setValuetype(v.getValuetype());
            s.setAssist("1".equals(v.getIsassist()));//R27 佐证值：不参与得分
            s.setMinval(v.getMinval());
            s.setMaxval(v.getMaxval());
            s.setScale(v.getScale());
            s.setUnit(v.getUnit());
            s.setExnames(v.getExnames());
            s.setIsrequired(v.getIsrequired());
            s.setInputtip(v.getInputtip());
            s.setValidlen(v.getValidlen());
            s.setMetaFrozen(true);
            if (StringUtils.isNotBlank(v.getOptions())) {
                try {
                    s.setOptions(JSON.parseArray(v.getOptions(), Scheme.OptionDef.class));
                } catch (Exception ignore) {
                    //选项串损坏按无选项处置（引擎侧缺值/报错路径覆盖），装载不因单值定义炸整包
                }
            }
            out.add(s);
        }
        return out;
    }

    /** 引用行：refprojectid→被引项目 prokey 解析（refScores 按 prokey 对齐；F3.5 行表） */
    private List<Scheme.RefLine> loadRefs(String projectId) {
        List<Scheme.RefLine> out = new ArrayList<>();
        for (PerfGroupRefproject r : perfGroupRefprojectDao.findAllByProject(projectId)) {
            Scheme.RefLine s = new Scheme.RefLine();
            s.setGroupId(r.getGroupid());
            s.setRefProjectId(r.getRefprojectid());
            s.setInstaggr(r.getInstaggr());
            s.setMissingpolicy(r.getMissingpolicy());
            s.setWeight(r.getWeight());
            PerfProject refProject = perfProjectDao.findById(r.getRefprojectid());
            s.setProkey(refProject == null ? r.getRefprojectid() : refProject.getProkey());
            out.add(s);
        }
        return out;
    }

    /** 数值参数声明汇总：项目内全部评价组 PARAMJSON 并集（项目级命名空间） */
    private List<Scheme.ParamDef> loadParamDefs(List<Scheme.Group> groups) {
        Map<String, Scheme.ParamDef> merged = new LinkedHashMap<>();
        for (Scheme.Group g : groups) {
            PerfGroup raw = perfGroupDao.findById(g.getId());
            String paramJson = raw == null ? null : raw.getParamjson();
            if (StringUtils.isBlank(paramJson)) {
                continue;
            }
            JSONArray arr;
            try {
                arr = JSON.parseArray(paramJson);
            } catch (Exception e) {
                continue;
            }
            for (Object o : arr == null ? List.of() : arr) {
                if (!(o instanceof JSONObject)) {
                    continue;
                }
                JSONObject item = (JSONObject) o;
                String key = item.getString("key");
                if (StringUtils.isBlank(key) || merged.containsKey(key)) {
                    continue;
                }
                Scheme.ParamDef p = new Scheme.ParamDef();
                p.setKey(key);
                p.setRefProjectId(item.getString("refprojectid"));
                p.setMissingpolicy(item.getString("missingpolicy"));
                p.setInstaggr(item.getString("instaggr"));
                merged.put(key, p);
            }
        }
        return new ArrayList<>(merged.values());
    }

    /**
     * 可评宇宙解析（TicketNormalizer 契约的 service 侧实现）：
     * RATABLEJSON {gitemId:{values:[vkey]}} → unitId → (gitemId → 可评 valuekey 集合)。
     * 未配置该 gitemId=全值可评（不出现在返回 Map 的内层）；配置空集合=该单元只看不填（不产出项分）。
     * 旧 echo 键 2026-11-03 起废弃，解析忽略。
     */
    public Map<String, Map<String, Set<String>>> buildUniverse(Scheme scheme) {
        Map<String, Map<String, Set<String>>> universe = new LinkedHashMap<>();
        for (Scheme.Unit u : scheme.getUnits() == null ? List.<Scheme.Unit>of() : scheme.getUnits()) {
            //F7-S4：7 型系统通道无人工填写宇宙（RATABLEJSON 保存期钉 null），显式跳过防误配污染人工保存链
            if ("7".equals(u.getEvaltype()) || StringUtils.isBlank(u.getRatablejson())) {
                continue;
            }
            Map<String, Set<String>> unitUni = parseValueKeyJson(u.getRatablejson());
            if (!unitUni.isEmpty()) {
                universe.put(u.getId(), unitUni);
            }
        }
        return universe;
    }

    /**
     * F7-S2 共评有效宇宙：把单元维度 ratablejson 宇宙按 4 型组合并为组维度，
     * 供 {@code EngineInput.sharedUniverse} 与 N20 完整性闸消费。
     * <ul>
     *   <li>输出 groupId → (gitemId → 可写 valuekey 并集)；整组全可评时内层值为 null
     *       （与 EngineInput 契约一致：gitemId 键缺失=全值可评、空集=全通道不可写）；</li>
     *   <li>任一通道整体未配 ratablejson=整组全可评；任一通道对某挂接缺省（不含该 gitemId 键）
     *       =该挂接组级全可评，其余通道的收窄不再生效；</li>
     *   <li>多通道都显式配置时取并集；并集为空=该挂接不评。</li>
     * </ul>
     */
    public Map<String, Map<String, Set<String>>> buildSharedUniverse(Scheme scheme,
                                                                     Map<String, Map<String, Set<String>>> unitUniverse) {
        Set<String> wildcardGroups = new HashSet<>();
        Map<String, Set<String>> wildcardItemsByGroup = new LinkedHashMap<>();
        Map<String, Map<String, Set<String>>> mergedByGroup = new LinkedHashMap<>();
        if (scheme.getUnits() != null) {
            for (Scheme.Unit u : scheme.getUnits()) {
                Scheme.Group g = scheme.groupById.get(u.getGroupId());
                if (g == null || !"4".equals(g.getGrouptype()) || wildcardGroups.contains(g.getId())) {
                    continue;
                }
                //F7-S4：7 型单元从 EVALREF v3 合成显式宇宙（其接管值槽并入组必需宇宙，
                //block 缺采才能触发 N20 INCOMPLETE_SHARED）；对组内全部挂接出键——接管挂接放槽集、
                //未接管挂接放空集（N20 口径空集=不评），绝不让 7 型的"未配置"变成 wildcard 全可评，
                //否则纯系统组的未接管挂接会被虚扩为必填而永久 pending。
                //人工通道已宣告 wildcard 的挂接不收回（wildcardItems 由先序/后序人工通道维护，终态一致）。
                if ("7".equals(u.getEvaltype())) {
                    PerfExtractConfig extConfig = PerfEvalRefUtils.parseExtractQuietly(u.getEvalref());
                    Map<String, Set<String>> merged =
                            mergedByGroup.computeIfAbsent(g.getId(), k -> new LinkedHashMap<>());
                    Set<String> wildcardItems =
                            wildcardItemsByGroup.computeIfAbsent(g.getId(), k -> new LinkedHashSet<>());
                    for (Scheme.Gitem gi : scheme.gitemsByGroup.getOrDefault(g.getId(), List.of())) {
                        if (wildcardItems.contains(gi.getId())) {
                            continue;
                        }
                        Set<String> slots = new LinkedHashSet<>();
                        if (extConfig != null) {
                            slots.addAll(extConfig.valuesOf(gi.getId()).keySet());
                        }
                        merged.computeIfAbsent(gi.getId(), k -> new LinkedHashSet<>()).addAll(slots);
                    }
                    continue;
                }
                Map<String, Set<String>> uni = unitUniverse.get(u.getId());
                if (uni == null) {
                    wildcardGroups.add(g.getId());//通道整体缺省=整组全可评
                    continue;
                }
                Map<String, Set<String>> merged =
                        mergedByGroup.computeIfAbsent(g.getId(), k -> new LinkedHashMap<>());
                Set<String> wildcardItems =
                        wildcardItemsByGroup.computeIfAbsent(g.getId(), k -> new LinkedHashSet<>());
                for (Scheme.Gitem gi : scheme.gitemsByGroup.getOrDefault(g.getId(), List.of())) {
                    if (wildcardItems.contains(gi.getId())) {
                        continue;//已被缺省通道标记全可评
                    }
                    if (!uni.containsKey(gi.getId())) {
                        wildcardItems.add(gi.getId());
                        merged.remove(gi.getId());
                    } else {
                        merged.computeIfAbsent(gi.getId(), k -> new LinkedHashSet<>())
                                .addAll(uni.get(gi.getId()));
                    }
                }
            }
        }
        Map<String, Map<String, Set<String>>> out = new LinkedHashMap<>();
        for (Scheme.Group g : scheme.getGroups() == null ? List.<Scheme.Group>of() : scheme.getGroups()) {
            if (!"4".equals(g.getGrouptype())) {
                continue;
            }
            if (wildcardGroups.contains(g.getId())) {
                out.put(g.getId(), null);
            } else {
                out.put(g.getId(), mergedByGroup.getOrDefault(g.getId(), new LinkedHashMap<>()));
            }
        }
        return out;
    }

    /** 解析 {gitemId:{values:[vkey]}} 形态 JSON（RATABLEJSON/SHOWVALUEJSON 同构）；坏 JSON 按空 map */
    private static Map<String, Set<String>> parseValueKeyJson(String raw) {
        if (StringUtils.isBlank(raw)) {
            return Map.of();
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(raw);
        } catch (Exception e) {
            return Map.of();
        }
        if (obj == null || obj.isEmpty()) {
            return Map.of();
        }
        Map<String, Set<String>> out = new LinkedHashMap<>();
        for (String gitemId : obj.keySet()) {
            JSONObject conf = obj.getJSONObject(gitemId);
            if (conf == null) {
                continue;
            }
            Set<String> values = new LinkedHashSet<>();
            JSONArray arr = conf.getJSONArray("values");
            if (arr != null) {
                values.addAll(arr.toJavaList(String.class));
            }
            out.put(gitemId, values);
        }
        return out;
    }

    /** 子树组集合（treecode 前缀匹配，含自身；根组 treecode=自身 ID 链） */
    public static Set<String> subtreeGroupIds(Scheme scheme, String groupId) {
        Scheme.Group self = scheme.groupById.get(groupId);
        if (self == null) {
            throw new RuntimeException("分组不存在:" + groupId);
        }
        String prefix = StringUtils.isBlank(self.getTreecode())
                ? self.getId() : self.getTreecode();
        Set<String> ids = new HashSet<>();
        ids.add(self.getId());
        for (Scheme.Group g : scheme.getGroups()) {
            if (g.getId().equals(self.getId())) {
                continue;
            }
            String tc = StringUtils.isBlank(g.getTreecode()) ? g.getId() : g.getTreecode();
            if (tc.startsWith(prefix)) {
                ids.add(g.getId());
            }
        }
        return ids;
    }
}
