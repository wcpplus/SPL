package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfItypeDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfPtypeDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.dao.PerfRruleDao;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.dao.PerfTdataDao;
import org.farm2.perf.dao.PerfTdataGroupDao;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfItype;
import org.farm2.perf.domain.PerfItypeRel;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfPtype;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.domain.PerfRrule;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.dto.package_dto.PerfPackageFormat;
import org.farm2.perf.dto.package_dto.PerfPackageImportDto;
import org.farm2.perf.dto.package_dto.PerfPackageImportPreviewDto;
import org.farm2.perf.utils.PerfKeyValidUtils;
import org.farm2.perf.utils.PerfPackageErrorCode;
import org.farm2.perf.utils.PerfPackageIntegrity;
import org.farm2.perf.utils.PerfPackageIssue;
import org.farm2.perf.utils.PerfPackageRefTranslator;
import org.farm2.perf.utils.PerfPackageStructureValidator;
import org.farm2.perf.utils.PerfRruleUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 考核方案包导入器（v1 纯模板口径，与 {@link PerfProjectPackageService} 导出对称）。
 * <p>
 * 业务键→库内新 ID 的反向解析：grpkey/unitkey/indkey/360 组名/PROKEY 各自建映射，
 * 单事务写入。策略（2026-12-07 拍板）：PROKEY 冲突预检报错由用户改名；指标 INDKEY 冲突复用库内不覆盖；
 * 指标分类/战略目标路径缺失不绑定+警告；悬空引用行/未登记事件规则跳过+警告；
 * 环境字段（考核范围/候选范围/分段机构/面谈人）包内本就为空，导入后由管理员补配。
 *
 * @author farm2-perf
 */
@Service
public class PerfPackageImportService {

    private static final String NONE = "NONE";
    private static final Pattern HEX32 = Pattern.compile("(?<![0-9a-f])[0-9a-f]{32}(?![0-9a-f])");

    private final PerfProjectDao perfProjectDao;
    private final PerfPtypeDao perfPtypeDao;
    private final PerfGroupDao perfGroupDao;
    private final PerfRaterGroupDao perfRaterGroupDao;
    private final PerfGitemDao perfGitemDao;
    private final PerfEunitDao perfEunitDao;
    private final PerfGroupRefprojectDao perfGroupRefprojectDao;
    private final PerfRruleDao perfRruleDao;
    private final PerfIndicatorDao perfIndicatorDao;
    private final PerfIvalueDao perfIvalueDao;
    private final PerfItypeDao perfItypeDao;
    private final PerfTargetDao perfTargetDao;
    private final PerfTdataDao perfTdataDao;
    private final PerfTdataGroupDao perfTdataGroupDao;

    public PerfPackageImportService(PerfProjectDao perfProjectDao, PerfPtypeDao perfPtypeDao,
                                    PerfGroupDao perfGroupDao, PerfRaterGroupDao perfRaterGroupDao,
                                    PerfGitemDao perfGitemDao, PerfEunitDao perfEunitDao,
                                    PerfGroupRefprojectDao perfGroupRefprojectDao, PerfRruleDao perfRruleDao,
                                    PerfIndicatorDao perfIndicatorDao, PerfIvalueDao perfIvalueDao,
                                    PerfItypeDao perfItypeDao, PerfTargetDao perfTargetDao,
                                    PerfTdataDao perfTdataDao, PerfTdataGroupDao perfTdataGroupDao) {
        this.perfProjectDao = perfProjectDao;
        this.perfPtypeDao = perfPtypeDao;
        this.perfGroupDao = perfGroupDao;
        this.perfRaterGroupDao = perfRaterGroupDao;
        this.perfGitemDao = perfGitemDao;
        this.perfEunitDao = perfEunitDao;
        this.perfGroupRefprojectDao = perfGroupRefprojectDao;
        this.perfRruleDao = perfRruleDao;
        this.perfIndicatorDao = perfIndicatorDao;
        this.perfIvalueDao = perfIvalueDao;
        this.perfItypeDao = perfItypeDao;
        this.perfTargetDao = perfTargetDao;
        this.perfTdataDao = perfTdataDao;
        this.perfTdataGroupDao = perfTdataGroupDao;
    }

    /*--------------------------------- 预检（只读） ---------------------------------*/

    public PerfPackageImportPreviewDto preview(byte[] fileBytes) {
        PerfPackageImportPreviewDto dto = new PerfPackageImportPreviewDto();
        List<PerfPackageIssue> issues = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        JSONObject root;
        try {
            root = parseRoot(fileBytes, issues);
        } catch (RuntimeException e) {
            //防御性兜底：parseRoot 内部已吞掉 JSON 解析异常，走到这里视同坏包
            issues.add(PerfPackageIssue.of(PerfPackageErrorCode.PKG_JSON_MALFORMED, e.getMessage()));
            dto.setCanImport(false);
            applyIssues(dto, issues);
            return dto;
        }
        if (root == null) {
            dto.setCanImport(false);
            applyIssues(dto, issues);
            return dto;
        }
        JSONObject manifest = root.getJSONObject(PerfPackageFormat.MANIFEST);
        dto.setFormatVersion(manifest.getInteger("formatVersion"));
        dto.setSourceProkey(manifest.getString("sourceProkey"));
        dto.setSourceName(manifest.getString("sourceName"));
        dto.setDefaultProkey(manifest.getString("sourceProkey"));
        dto.setDefaultName(StringUtils.defaultIfBlank(manifest.getString("sourceName"), "导入项目") + "-导入");

        JSONArray groups = root.getJSONArray(PerfPackageFormat.GROUPS);
        JSONArray raterGroups = root.getJSONArray(PerfPackageFormat.RATER_GROUPS);
        JSONArray gitems = root.getJSONArray(PerfPackageFormat.GITEMS);
        JSONArray units = root.getJSONArray(PerfPackageFormat.UNITS);
        JSONArray refLines = root.getJSONArray(PerfPackageFormat.REF_LINES);
        JSONArray rules = root.getJSONArray(PerfPackageFormat.RULES);
        JSONArray indicators = root.getJSONArray(PerfPackageFormat.INDICATORS);

        //结构自洽校验（导出/导入共用同一规则源）
        issues.addAll(PerfPackageStructureValidator.validate(root));
        //完整性指纹核验（老包无指纹自动跳过）
        PerfPackageIntegrity.verify(root, issues);

        //PROKEY 冲突
        boolean prokeyConflict = perfProjectDao.findByProkey(manifest.getString("sourceProkey")) != null;
        dto.setProkeyConflict(prokeyConflict);
        if (prokeyConflict) {
            issues.add(PerfPackageIssue.of(PerfPackageErrorCode.PKG_PROKEY_CONFLICT,
                    "项目标识「" + manifest.getString("sourceProkey") + "」在目标库已存在，请改用新标识"));
        }

        //指标复用/新建统计与树路径探测
        Map<String, String> itypePathToId = buildPathIndex(perfItypeDao.findAllEnabled(),
                PerfItype::getId, PerfItype::getParentid, PerfItype::getName);
        Map<String, String> targetPathToId = buildPathIndex(perfTargetDao.findAllForMap(),
                PerfTarget::getId, PerfTarget::getParentid, PerfTarget::getName);
        int reused = 0;
        int created = 0;
        for (Object o : indicators == null ? List.of() : indicators) {
            JSONObject ind = (JSONObject) o;
            String indkey = ind.getString("indkey");
            if (perfIndicatorDao.findByIndkey(indkey) != null) {
                reused++;
            } else {
                created++;
                probeTreeBindings(ind, itypePathToId, targetPathToId, warnings);
            }
        }

        //悬空引用与事件登记探测
        int skippedRefs = 0;
        for (Object o : refLines == null ? List.of() : refLines) {
            JSONObject r = (JSONObject) o;
            String refProkey = r.getString("refProkey");
            if (StringUtils.isBlank(refProkey) || perfProjectDao.findByProkey(refProkey) == null) {
                skippedRefs++;
                warnings.add("引用项目「" + refProkey + "」在目标库不存在，对应引用行将跳过");
            }
        }
        int skippedRules = 0;
        for (Object o : rules == null ? List.of() : rules) {
            JSONObject r = (JSONObject) o;
            String actionType = r.getString("actiontype");
            if (!isEventRegistered(actionType)) {
                skippedRules++;
                warnings.add("结果规则动作事件「" + actionType + "」未在目标库事件目录登记，该规则将跳过");
            }
        }

        PerfPackageImportPreviewDto.Summary s = dto.getSummary();
        s.setGroups(size(groups));
        s.setRaterGroups(size(raterGroups));
        s.setGitems(size(gitems));
        s.setUnits(size(units));
        s.setRefLines(size(refLines));
        s.setRules(size(rules));
        s.setIndicatorsReused(reused);
        s.setIndicatorsNew(created);
        s.setSkippedRefs(skippedRefs);
        s.setSkippedRules(skippedRules);
        JSONArray testData = root.getJSONArray(PerfPackageFormat.TEST_DATA);
        s.setTestDataSets(testData == null ? 0 : testData.size());
        if (testData != null && HEX32.matcher(testData.toJSONString()).find()) {
            warnings.add("测试数据含源环境失效引用，导入后试算将提示偏差，不影响方案本体导入");
        }

        applyIssues(dto, issues);
        dto.setWarnings(warnings);
        dto.setCanImport(issues.isEmpty());
        return dto;
    }

    /** 机器码问题清单拆成响应 DTO 的两个并行数组（等长、同序、按下标一一对应） */
    private static void applyIssues(PerfPackageImportPreviewDto dto, List<PerfPackageIssue> issues) {
        List<String> errors = new ArrayList<>(issues.size());
        List<String> errorCodes = new ArrayList<>(issues.size());
        for (PerfPackageIssue issue : issues) {
            errors.add(issue.message());
            errorCodes.add(issue.code().name());
        }
        dto.setErrors(errors);
        dto.setErrorCodes(errorCodes);
    }

    /*--------------------------------- 导入写入（单事务） ---------------------------------*/

    @Transactional(rollbackFor = Exception.class)
    public PerfProject doImport(byte[] fileBytes, PerfPackageImportDto dto) {
        List<PerfPackageIssue> parseIssues = new ArrayList<>();
        JSONObject root = parseRoot(fileBytes, parseIssues);
        if (!parseIssues.isEmpty()) {
            throw new RuntimeException(parseIssues.get(0).message());
        }
        //防绕过：再跑一遍硬校验与冲突检查
        String prokey = StringUtils.trim(dto.getProkey());
        PerfKeyValidUtils.validateFormulaKey(prokey, "项目key");
        if (perfProjectDao.findByProkey(prokey) != null) {
            throw new RuntimeException("项目标识「" + prokey + "」已存在，请改用新标识");
        }
        String name = StringUtils.trimToEmpty(dto.getName());
        if (name.isEmpty()) {
            throw new RuntimeException("新项目名称不能为空");
        }

        JSONObject projectJson = root.getJSONObject(PerfPackageFormat.PROJECT);
        JSONArray groupsJson = root.getJSONArray(PerfPackageFormat.GROUPS);
        JSONArray raterGroupsJson = root.getJSONArray(PerfPackageFormat.RATER_GROUPS);
        JSONArray gitemsJson = root.getJSONArray(PerfPackageFormat.GITEMS);
        JSONArray unitsJson = root.getJSONArray(PerfPackageFormat.UNITS);
        JSONArray refLinesJson = root.getJSONArray(PerfPackageFormat.REF_LINES);
        JSONArray rulesJson = root.getJSONArray(PerfPackageFormat.RULES);
        JSONArray indicatorsJson = root.getJSONArray(PerfPackageFormat.INDICATORS);
        //防绕过：结构自洽校验与导出端同一规则源
        List<PerfPackageIssue> structureErrors = PerfPackageStructureValidator.validate(root);
        if (!structureErrors.isEmpty()) {
            throw new RuntimeException(structureErrors.get(0).message());
        }
        //防绕过：完整性指纹核验
        List<PerfPackageIssue> integrityErrors = new ArrayList<>();
        PerfPackageIntegrity.verify(root, integrityErrors);
        if (!integrityErrors.isEmpty()) {
            throw new RuntimeException(integrityErrors.get(0).message());
        }

        //① 指标先行（复用/新建），建 indkey→指标ID 账
        Map<String, String> indkeyToId = upsertIndicators(indicatorsJson);

        //② 项目主行（环境字段按纯模板默认值）
        PerfProject project = new PerfProject();
        FarmDbFields.initInsertBean(project, FarmUserContextLoader.getCurrentUser());
        project.setProkey(prokey);
        project.setName(name);
        project.setCategoryid(resolveCategory(dto.getCategoryid()));
        project.setPostscope(null);//全员，导入后管理员重圈
        project.setCycletype(projectJson.getString("cycletype"));
        project.setCycleanchor(projectJson.getString("cycleanchor"));
        project.setNograde(projectJson.getString("nograde"));
        project.setNeedconfirm(projectJson.getString("needconfirm"));
        project.setNeedmgrconfirm(projectJson.getString("needmgrconfirm"));
        project.setConfirmdays(projectJson.getInteger("confirmdays"));
        project.setGradejson(projectJson.getString("gradejson"));//已是 distScope=1/segmentOrgs 空
        project.setPublishdays(projectJson.getInteger("publishdays"));
        project.setAppealdays(projectJson.getInteger("appealdays"));
        project.setInterviewmode("0");//面谈不指定
        project.setWarnjson(projectJson.getString("warnjson"));
        project.setPubstate("0");//恒草稿
        perfProjectDao.insert(project);
        projectIdHolder.set(project.getId());
        try {
            //③ 组树（多轮建组，父先于子；grpkey→新ID）
            Map<String, String> grpkeyToId = importGroups(groupsJson);

            //④ 360 组空壳（组名→新ID，无候选范围）
            Map<String, String> raterNameToId = importRaterGroups(raterGroupsJson, project.getId());

            //⑤ 挂接（grpkey+indkey 复合定位；vetojson.scope grpkey→新组ID）
            Map<String, String> gitemKeyToId = importGitems(gitemsJson, grpkeyToId, indkeyToId);

            //⑥ 单元（evalref 6 型组名→新组ID；ratable/showvalue indkey→新挂接ID）
            Map<String, String> unitkeyToId =
                    importUnits(unitsJson, grpkeyToId, raterNameToId, gitemKeyToId, project.getId());

            //⑦ 引用行（refProkey 查得到才建）+ 组 PARAMJSON 反向翻译
            importRefLines(refLinesJson, grpkeyToId);
            rewriteGroupParamJson(groupsJson, grpkeyToId, project);

            //⑧ 结果规则（事件登记才插）
            importRules(rulesJson, project.getId());

            //⑨ 可选：试算测试数据（包内无 testData 段则跳过；导入后统一未启用）
            importTestData(root.getJSONArray(PerfPackageFormat.TEST_DATA),
                    grpkeyToId, unitkeyToId, gitemKeyToId, project.getId());

            return project;
        } finally {
            projectIdHolder.remove();
        }
    }

    /*--------------------------------- 指标复用/新建 ---------------------------------*/

    private Map<String, String> upsertIndicators(JSONArray indicatorsJson) {
        Map<String, String> indkeyToId = new HashMap<>();
        if (indicatorsJson == null) {
            return indkeyToId;
        }
        Map<String, String> itypePathToId = buildPathIndex(perfItypeDao.findAllEnabled(),
                PerfItype::getId, PerfItype::getParentid, PerfItype::getName);
        Map<String, String> targetPathToId = buildPathIndex(perfTargetDao.findAllForMap(),
                PerfTarget::getId, PerfTarget::getParentid, PerfTarget::getName);
        for (Object o : indicatorsJson) {
            JSONObject json = (JSONObject) o;
            String indkey = json.getString("indkey");
            PerfIndicator existing = perfIndicatorDao.findByIndkey(indkey);
            if (existing != null) {
                indkeyToId.put(indkey, existing.getId());//复用不覆盖
                continue;
            }
            PerfIndicator ind = new PerfIndicator();
            FarmDbFields.initInsertBean(ind, FarmUserContextLoader.getCurrentUser());
            ind.setIndkey(indkey);
            ind.setName(json.getString("name"));
            ind.setScoreformula(json.getString("scoreformula"));
            ind.setTags(json.getString("tags"));
            ind.setContent(json.getString("content"));
            String targetId = targetPathToId.getOrDefault(json.getString("targetPath"), NONE);
            ind.setTargetid(StringUtils.isBlank(targetId) ? NONE : targetId);
            perfIndicatorDao.insert(ind);

            //值槽
            JSONArray values = json.getJSONArray("values");
            if (values != null) {
                int sort = 1;
                for (Object vo : values) {
                    JSONObject vj = (JSONObject) vo;
                    PerfIvalue v = new PerfIvalue();
                    FarmDbFields.initInsertBean(v, FarmUserContextLoader.getCurrentUser());
                    v.setIndid(ind.getId());
                    v.setValuekey(vj.getString("valuekey"));
                    v.setName(vj.getString("name"));
                    v.setValuetype(vj.getString("valuetype"));
                    v.setMinval(vj.getBigDecimal("minval"));
                    v.setMaxval(vj.getBigDecimal("maxval"));
                    v.setScale(vj.getInteger("scale"));
                    v.setUnit(vj.getString("unit"));
                    v.setOptions(vj.getString("options"));
                    v.setExnames(vj.getString("exnames"));
                    v.setIsrequired(vj.getString("isrequired"));
                    v.setIsassist(vj.getString("isassist"));
                    v.setInputtip(vj.getString("inputtip"));
                    v.setValidlen(vj.getInteger("validlen"));
                    v.setSortcode(vj.getInteger("sortcode") == null ? sort : vj.getInteger("sortcode"));
                    perfIvalueDao.insert(v);
                    sort++;
                }
            }
            //分类路径匹配（找不到不绑定）
            JSONArray typePaths = json.getJSONArray("itypePaths");
            if (typePaths != null) {
                for (Object tp : typePaths) {
                    String typeId = itypePathToId.get(String.valueOf(tp));
                    if (StringUtils.isNotBlank(typeId)) {
                        PerfItypeRel rel = new PerfItypeRel();
                        FarmDbFields.initInsertBean(rel, FarmUserContextLoader.getCurrentUser());
                        rel.setIndid(ind.getId());
                        rel.setTypeid(typeId);
                        perfIndicatorDao.insertRel(rel);
                    }
                }
            }
            indkeyToId.put(indkey, ind.getId());
        }
        return indkeyToId;
    }

    /*--------------------------------- 组/360 组 ---------------------------------*/

    private Map<String, String> importGroups(JSONArray groupsJson) {
        Map<String, String> grpkeyToId = new HashMap<>();
        if (groupsJson == null) {
            return grpkeyToId;
        }
        //多轮：父 grpkey 已建则本轮可建，guard 防坏包死循环
        Set<String> pending = new LinkedHashSet<>();
        groupsJson.forEach(o -> pending.add(((JSONObject) o).getString("grpkey")));
        int guard = 0;
        while (!pending.isEmpty() && guard++ < groupsJson.size() + 2) {
            for (Object o : groupsJson) {
                JSONObject gj = (JSONObject) o;
                String grpkey = gj.getString("grpkey");
                if (grpkeyToId.containsKey(grpkey)) {
                    continue;
                }
                String parentGrpkey = gj.getString("parentGrpkey");
                String parentId = NONE.equals(parentGrpkey) ? null : grpkeyToId.get(parentGrpkey);
                if (!NONE.equals(parentGrpkey) && parentId == null) {
                    continue;//父未就绪，下一轮
                }
                PerfGroup g = new PerfGroup();
                FarmDbFields.initInsertBean(g, FarmUserContextLoader.getCurrentUser());
                g.setProjectid(projectIdHolder.get());
                g.setParentid(NONE.equals(parentGrpkey) ? NONE : parentId);
                g.setGrpkey(grpkey);
                g.setName(gj.getString("name"));
                g.setGrouptype(gj.getString("grouptype"));
                g.setWeight(gj.getBigDecimal("weight"));
                g.setMaxscore(gj.getBigDecimal("maxscore"));
                g.setMinscore(gj.getBigDecimal("minscore"));
                g.setCapplus(gj.getBigDecimal("capplus"));
                g.setCapminus(gj.getBigDecimal("capminus"));
                g.setInitscore(gj.getBigDecimal("initscore"));
                g.setFormula(gj.getString("formula"));
                g.setChildaggr(gj.getString("childaggr"));
                g.setRefgroups(gj.getString("refgroups"));
                g.setSortcode(gj.getInteger("sortcode"));
                perfGroupDao.insert(g);//ID 生成后补 projectid/treecode
                g.setProjectid(projectIdHolder.get());
                g.setTreecode(NONE.equals(parentGrpkey) ? g.getId()
                        : perfGroupDao.findById(parentId).getTreecode() + g.getId());
                perfGroupDao.update(g);
                grpkeyToId.put(grpkey, g.getId());
                pending.remove(grpkey);
            }
        }
        if (!pending.isEmpty()) {
            throw new RuntimeException("分组树存在无法定位父级的 grpkey:" + pending);
        }
        return grpkeyToId;
    }

    /** 组导入期间共享当前项目 ID（project 先于组创建），finally 中清理防线程池泄漏 */
    private final ThreadLocal<String> projectIdHolder = new ThreadLocal<>();

    private Map<String, String> importRaterGroups(JSONArray raterGroupsJson, String projectId) {
        Map<String, String> nameToId = new HashMap<>();
        if (raterGroupsJson == null) {
            return nameToId;
        }
        for (Object o : raterGroupsJson) {
            JSONObject rj = (JSONObject) o;
            PerfRaterGroup rg = new PerfRaterGroup();
            FarmDbFields.initInsertBean(rg, FarmUserContextLoader.getCurrentUser());
            rg.setProjectid(projectId);
            rg.setName(rj.getString("name"));
            //纯模板：候选范围不导入，空壳组待管理员重配；SCOPEJSON 为 NOT NULL，用空 JSON 占位
            rg.setScopejson("{}");
            rg.setPickmode(rj.getString("pickmode"));
            rg.setRatercount(rj.getInteger("ratercount"));
            rg.setMinrater(rj.getInteger("minrater"));
            rg.setSortcode(rj.getInteger("sortcode"));
            perfRaterGroupDao.insert(rg);
            nameToId.put(rg.getName(), rg.getId());
        }
        return nameToId;
    }

    /*--------------------------------- 挂接/单元 ---------------------------------*/

    private Map<String, String> importGitems(JSONArray gitemsJson, Map<String, String> grpkeyToId,
                                            Map<String, String> indkeyToId) {
        Map<String, String> keyToId = new HashMap<>();
        if (gitemsJson == null) {
            return keyToId;
        }
        for (Object o : gitemsJson) {
            JSONObject gj = (JSONObject) o;
            String groupId = grpkeyToId.get(gj.getString("grpkey"));
            String indicatorId = indkeyToId.get(gj.getString("indkey"));
            if (groupId == null || indicatorId == null) {
                throw new RuntimeException("挂接定位失败 grpkey=" + gj.getString("grpkey")
                        + " indkey=" + gj.getString("indkey"));
            }
            PerfGitem gi = new PerfGitem();
            FarmDbFields.initInsertBean(gi, FarmUserContextLoader.getCurrentUser());
            gi.setProjectid(projectIdHolder.get());
            gi.setGroupid(groupId);
            gi.setIndid(indicatorId);
            gi.setWeight(gj.getBigDecimal("weight"));
            gi.setDynamicadd(gj.getString("dynamicadd"));
            gi.setAggrfunc(gj.getString("aggrfunc"));
            gi.setTargetjson(gj.getString("targetjson"));
            gi.setMapjson(gj.getString("mapjson"));
            gi.setVeto(gj.getString("veto"));
            gi.setVetojson(rewriteVetojsonImport(gj.getString("vetojson"), grpkeyToId));
            gi.setScoreformula(gj.getString("scoreformula"));
            gi.setSortcode(gj.getInteger("sortcode"));
            perfGitemDao.insert(gi);
            keyToId.put(gj.getString("grpkey") + "/" + gj.getString("indkey"), gi.getId());
        }
        return keyToId;
    }

    /** VETOJSON.action.scope：grpkey 反向翻译为新组 ID */
    private String rewriteVetojsonImport(String raw, Map<String, String> grpkeyToId) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        JSONObject o = JSON.parseObject(raw);
        JSONObject action = o.getJSONObject("action");
        if (action != null && StringUtils.isNotBlank(action.getString("scope"))) {
            String newId = grpkeyToId.get(action.getString("scope"));
            if (newId == null) {
                throw new RuntimeException("加减分作用域 grpkey 无法定位:" + action.getString("scope"));
            }
            action.put("scope", newId);
        }
        return JSON.toJSONString(o);
    }

    private Map<String, String> importUnits(JSONArray unitsJson, Map<String, String> grpkeyToId,
                            Map<String, String> raterNameToId, Map<String, String> gitemKeyToId,
                            String projectId) {
        Map<String, String> unitkeyToId = new HashMap<>();
        if (unitsJson == null) {
            return unitkeyToId;
        }
        for (Object o : unitsJson) {
            JSONObject uj = (JSONObject) o;
            String groupId = grpkeyToId.get(uj.getString("grpkey"));
            if (groupId == null) {
                throw new RuntimeException("单元所属 grpkey 无法定位:" + uj.getString("grpkey"));
            }
            PerfEunit u = new PerfEunit();
            FarmDbFields.initInsertBean(u, FarmUserContextLoader.getCurrentUser());
            u.setProjectid(projectId);
            u.setGroupid(groupId);
            u.setUnitkey(uj.getString("unitkey"));
            u.setName(uj.getString("name"));
            u.setEvaltype(uj.getString("evaltype"));
            u.setEvalref(rewriteEvalRefImport(uj.getString("evaltype"), uj.getString("evalref"),
                    raterNameToId));
            u.setFailsafe(uj.getString("failsafe"));
            u.setShowunits(uj.getString("showunits"));
            u.setUnitaggr(uj.getString("unitaggr"));
            u.setItemagg(uj.getString("itemagg"));
            u.setFormulaItem(uj.getString("formulaItem"));
            u.setAnonymous(uj.getString("anonymous"));
            u.setWeight(uj.getBigDecimal("weight"));
            u.setRatablejson(rewriteGitemKeyedImport(uj.getString("ratablejson"),
                    uj.getString("grpkey"), gitemKeyToId));
            u.setShowvaluejson(rewriteGitemKeyedImport(uj.getString("showvaluejson"),
                    uj.getString("grpkey"), gitemKeyToId));
            u.setShowrowlock(uj.getString("showrowlock"));
            u.setWindjson(uj.getString("windjson"));
            u.setSortcode(uj.getInteger("sortcode"));
            perfEunitDao.insert(u);
            unitkeyToId.put(u.getUnitkey(), u.getId());
        }
        return unitkeyToId;
    }

    /*--------------------------------- 试算测试数据（可选段） ---------------------------------*/

    /**
     * 还原测试套与组行：DATAJSON 业务键反向映射为新库 ID；
     * 套统一 ISACTIVE=0（未启用，导入后由管理员切换）；映射缺失保留原值，试算偏差告警承接。
     */
    private void importTestData(JSONArray testDataJson, Map<String, String> grpkeyToId,
                                Map<String, String> unitkeyToId, Map<String, String> gitemKeyToId,
                                String projectId) {
        if (testDataJson == null || testDataJson.isEmpty()) {
            return;
        }
        for (Object so : testDataJson) {
            JSONObject sj = (JSONObject) so;
            PerfTdata set = new PerfTdata();
            FarmDbFields.initInsertBean(set, FarmUserContextLoader.getCurrentUser());
            set.setProjectid(projectId);
            set.setSetname(sj.getString("setname"));
            set.setSortcode(sj.getInteger("sortcode"));
            set.setIsactive("0");//恒未启用
            set.setPersonjson(sj.getString("personjson"));//导出已剥离 HR 字段
            set.setParamvals(sj.getString("paramvals"));
            perfTdataDao.insert(set);

            JSONArray groupRows = sj.getJSONArray("groups");
            if (groupRows == null) {
                continue;
            }
            for (Object go : groupRows) {
                JSONObject gj = (JSONObject) go;
                String grpkey = gj.getString("grpkey");
                String groupId = grpkeyToId.get(grpkey);
                if (groupId == null) {
                    throw new RuntimeException("测试数据引用了包内不存在的 grpkey:" + grpkey);
                }
                PerfTdataGroup tg = new PerfTdataGroup();
                FarmDbFields.initInsertBean(tg, FarmUserContextLoader.getCurrentUser());
                tg.setTdataid(set.getId());
                tg.setGroupid(groupId);
                tg.setProjectid(projectId);
                tg.setDatajson(PerfPackageRefTranslator.rewriteTdataForImport(
                        gj.getString("dataJson"), grpkey, grpkeyToId, unitkeyToId, gitemKeyToId));
                perfTdataGroupDao.insert(tg);
            }
        }
    }

    /** EVALREF 反向：6 型 raterGroupName→新组 ID；1/2 型 NONE 原样 */
    private String rewriteEvalRefImport(String evaltype, String raw, Map<String, String> raterNameToId) {
        if (StringUtils.isBlank(raw) || NONE.equals(raw.trim())) {
            return raw;
        }
        if ("6".equals(evaltype)) {
            JSONObject o = JSON.parseObject(raw);
            String groupName = o.getString("raterGroupName");
            String newId = raterNameToId.get(groupName);
            if (newId == null) {
                throw new RuntimeException("360 评价人组名无法定位:" + groupName);
            }
            JSONObject out = new JSONObject(new LinkedHashMap<>());
            out.put("raterGroupId", newId);
            out.put("name", groupName);
            return JSON.toJSONString(out);
        }
        return raw;//1/2 型为 NONE
    }

    /** RATABLEJSON/SHOWVALUEJSON 反向：顶层 indkey 键→同组新挂接 ID */
    private String rewriteGitemKeyedImport(String raw, String grpkey, Map<String, String> gitemKeyToId) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        JSONObject o = JSON.parseObject(raw);
        JSONObject out = new JSONObject(new LinkedHashMap<>());
        for (String indkey : o.keySet()) {
            String gitemId = gitemKeyToId.get(grpkey + "/" + indkey);
            if (gitemId == null) {
                throw new RuntimeException("共填/回显配置引用的指标在同组挂接中不存在:" + grpkey + "/" + indkey);
            }
            out.put(gitemId, o.get(indkey));
        }
        return JSON.toJSONString(out);
    }

    /*--------------------------------- 引用行/参数/规则 ---------------------------------*/

    private void importRefLines(JSONArray refLinesJson, Map<String, String> grpkeyToId) {
        if (refLinesJson == null) {
            return;
        }
        for (Object o : refLinesJson) {
            JSONObject rj = (JSONObject) o;
            String refProkey = rj.getString("refProkey");
            PerfProject refProject = StringUtils.isBlank(refProkey) ? null : perfProjectDao.findByProkey(refProkey);
            if (refProject == null) {
                continue;//预检已警告，悬空跳过
            }
            PerfGroupRefproject r = new PerfGroupRefproject();
            FarmDbFields.initInsertBean(r, FarmUserContextLoader.getCurrentUser());
            r.setProjectid(projectIdHolder.get());
            r.setGroupid(grpkeyToId.get(rj.getString("grpkey")));
            r.setRefprojectid(refProject.getId());
            r.setInstaggr(rj.getString("instaggr"));
            r.setMissingpolicy(rj.getString("missingpolicy"));
            r.setWeight(rj.getBigDecimal("weight"));
            r.setSortcode(rj.getInteger("sortcode"));
            perfGroupRefprojectDao.insert(r);
        }
    }

    /** 组 PARAMJSON 反向：refProkey→项目 ID；自引→新项目；悬空条目跳过 */
    private void rewriteGroupParamJson(JSONArray groupsJson, Map<String, String> grpkeyToId, PerfProject project) {
        if (groupsJson == null) {
            return;
        }
        for (Object o : groupsJson) {
            JSONObject gj = (JSONObject) o;
            String paramJson = gj.getString("paramjson");
            if (StringUtils.isBlank(paramJson)) {
                continue;
            }
            JSONArray arr = JSON.parseArray(paramJson);
            JSONArray out = new JSONArray();
            for (Object io : arr) {
                JSONObject item = (JSONObject) io;
                String refProkey = item.getString("refProkey");
                String refId;
                if (Boolean.TRUE.equals(item.getBoolean("selfReference"))
                        || project.getProkey().equals(refProkey)) {
                    refId = project.getId();
                } else {
                    PerfProject ref = StringUtils.isBlank(refProkey) ? null : perfProjectDao.findByProkey(refProkey);
                    if (ref == null) {
                        continue;//悬空跳过
                    }
                    refId = ref.getId();
                }
                JSONObject norm = new JSONObject(new LinkedHashMap<>());
                norm.put("key", item.getString("key"));
                norm.put("prokey", item.getString("prokey"));
                norm.put("refprojectid", refId);
                norm.put("instaggr", item.getString("instaggr"));
                norm.put("missingpolicy", item.getString("missingpolicy"));
                out.add(norm);
            }
            PerfGroup g = new PerfGroup();
            g.setId(grpkeyToId.get(gj.getString("grpkey")));
            g.setParamjson(out.isEmpty() ? null : out.toJSONString());
            perfGroupDao.update(g);
        }
    }

    private void importRules(JSONArray rulesJson, String projectId) {
        if (rulesJson == null) {
            return;
        }
        for (Object o : rulesJson) {
            JSONObject rj = (JSONObject) o;
            if (!isEventRegistered(rj.getString("actiontype"))) {
                continue;//预检已警告，未登记跳过
            }
            PerfRrule r = new PerfRrule();
            FarmDbFields.initInsertBean(r, FarmUserContextLoader.getCurrentUser());
            r.setProjectid(projectId);
            r.setGrade(rj.getString("grade"));
            r.setTriggertype(rj.getString("triggertype"));
            r.setTrignum(rj.getInteger("trignum"));
            r.setActiontype(rj.getString("actiontype"));
            r.setParasjson(rj.getString("parasjson"));
            r.setSortcode(rj.getInteger("sortcode"));
            perfRruleDao.insert(r);
        }
    }

    private boolean isEventRegistered(String actionType) {
        if (StringUtils.isBlank(actionType)) {
            return false;
        }
        try {
            return PerfRruleUtils.requireEvent(actionType) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /*--------------------------------- 解析与校验 ---------------------------------*/

    private JSONObject parseRoot(byte[] fileBytes, List<PerfPackageIssue> issues) {
        if (fileBytes == null || fileBytes.length == 0) {
            issues.add(PerfPackageIssue.of(PerfPackageErrorCode.PKG_FILE_EMPTY, "上传文件为空"));
            return null;
        }
        JSONObject root;
        try {
            root = JSON.parseObject(new String(fileBytes, java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception e) {
            issues.add(PerfPackageIssue.of(PerfPackageErrorCode.PKG_JSON_MALFORMED, "方案包不是合法 JSON 文件"));
            return null;
        }
        if (root == null) {
            issues.add(PerfPackageIssue.of(PerfPackageErrorCode.PKG_ROOT_EMPTY, "方案包内容为空"));
            return null;
        }
        JSONObject manifest = root.getJSONObject(PerfPackageFormat.MANIFEST);
        if (manifest == null || manifest.getInteger("formatVersion") == null) {
            issues.add(PerfPackageIssue.of(PerfPackageErrorCode.PKG_MANIFEST_MISSING,
                    "缺少 manifest 或 formatVersion，不是合法方案包"));
            return null;
        }
        int version = manifest.getInteger("formatVersion");
        if (version > PerfPackageFormat.PACKAGE_FORMAT_VERSION) {
            issues.add(PerfPackageIssue.of(PerfPackageErrorCode.PKG_VERSION_UNSUPPORTED,
                    "方案包格式版本 v" + version + " 高于当前系统支持的 v"
                            + PerfPackageFormat.PACKAGE_FORMAT_VERSION + "，请升级系统后再导入"));
            return null;
        }
        //零库 ID 闸分段：主体段零容忍；testData 段漂移 ID 是导出端既定保留策略
        //（源项目残票，试算偏差告警承接），不阻断导入，预检 warnings 另行提示。
        //必须在副本上剔除 testData 检测：对 root 直接 remove+put 会改变键序，
        //导致完整性指纹（canonical 序列化）核验必然失败。
        JSONObject mainOnly = new JSONObject(root);
        mainOnly.remove(PerfPackageFormat.TEST_DATA);
        if (HEX32.matcher(mainOnly.toJSONString()).find()) {
            issues.add(PerfPackageIssue.of(PerfPackageErrorCode.PKG_RAW_ID_LEAK,
                    "方案包含未翻译的库内 ID，不符合纯模板格式，导入中止"));
            return null;
        }
        return root;
    }

    /*--------------------------------- 树路径 ---------------------------------*/

    private void probeTreeBindings(JSONObject indicator, Map<String, String> itypePathIndex,
                                   Map<String, String> targetPathIndex, List<String> warnings) {
        JSONArray typePaths = indicator.getJSONArray("itypePaths");
        if (typePaths != null) {
            for (Object tp : typePaths) {
                if (!itypePathIndex.containsKey(String.valueOf(tp))) {
                    warnings.add("指标「" + indicator.getString("indkey") + "」分类路径「" + tp
                            + "」在目标库无唯一匹配，导入后不绑定分类");
                }
            }
        }
        String targetPath = indicator.getString("targetPath");
        if (StringUtils.isNotBlank(targetPath) && !targetPathIndex.containsKey(targetPath)) {
            warnings.add("指标「" + indicator.getString("indkey") + "」战略目标路径「" + targetPath
                    + "」在目标库无唯一匹配，导入后不绑定目标");
        }
    }

    private String resolveCategory(String categoryid) {
        if (StringUtils.isBlank(categoryid) || NONE.equals(categoryid)) {
            return NONE;
        }
        PerfPtype ptype = perfPtypeDao.findById(categoryid);
        return ptype == null || "9".equals(ptype.getState()) ? NONE : categoryid;
    }

    /** 全量树→根到叶名称路径索引；重名路径不进索引（匹配视为不唯一→不绑定） */
    private <T> Map<String, String> buildPathIndex(List<T> all,
                                                   java.util.function.Function<T, String> idFn,
                                                   java.util.function.Function<T, String> parentFn,
                                                   java.util.function.Function<T, String> nameFn) {
        Map<String, T> byId = new LinkedHashMap<>();
        for (T t : all) {
            byId.put(idFn.apply(t), t);
        }
        Map<String, String> paths = new HashMap<>();
        Map<String, String> pathToId = new HashMap<>();
        Set<String> duplicated = new HashSet<>();
        for (T t : all) {
            List<String> chain = new ArrayList<>();
            Set<String> guard = new HashSet<>();
            T cur = t;
            while (cur != null && guard.add(idFn.apply(cur))) {
                chain.add(0, nameFn.apply(cur));
                String pid = parentFn.apply(cur);
                if (pid == null || NONE.equals(pid)) {
                    break;
                }
                cur = byId.get(pid);
            }
            String path = String.join(" / ", chain);
            paths.put(idFn.apply(t), path);
            if (pathToId.containsKey(path)) {
                duplicated.add(path);
            }
            pathToId.put(path, idFn.apply(t));
        }
        duplicated.forEach(pathToId::remove);
        return pathToId;
    }

    private int size(JSONArray arr) {
        return arr == null ? 0 : arr.size();
    }
}
