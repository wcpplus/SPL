package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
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
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfPtype;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.domain.PerfRrule;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.dto.package_dto.PerfPackageFormat;
import org.farm2.perf.utils.PerfFormulaUtils;
import org.farm2.perf.utils.PerfPackageRefTranslator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 考核方案包装配器（导出 v1 纯模板口径，纯只读无事务）。
 * <p>
 * v1 定稿去环境化：包内不含任何客户组织/人员数据——POSTSCOPE 考核范围、raterGroup 候选范围、
 * GRADEJSON 分段机构（distScope 同步重置为全体）、面谈指定人不导出；评价单元仅支持
 * 本人(1)/直属上级(2)/360 评价组(6) 三型，3/4/5/7 型装配期硬阻断（预检与导出同一关口）。
 * 库内 32 位 ID 翻译为项目内业务键（grpkey/unitkey/indkey/prokey/组名），
 * 装配收尾跑 32 位 ID 泄漏正则闸。指标库（含公式闭包）、指标分类/战略目标名称路径随包。
 *
 * @author farm2-perf
 */
@Service
public class PerfProjectPackageService {

    /** 32 位小写 hex（FarmUUID 去横线形态）泄漏闸；NONE 等业务串不匹配 */
    private static final Pattern HEX32 = Pattern.compile("(?<![0-9a-f])[0-9a-f]{32}(?![0-9a-f])");
    private static final String NONE = "NONE";
    private static final String PATH_SEP = " / ";
    /** v1 可入包的评价单元类型：本人/直属上级/360 评价组 */
    private static final Set<String> SUPPORTED_EVAL_TYPES = Set.of("1", "2", "6");

    @Autowired private PerfProjectDao perfProjectDao;
    @Autowired private PerfPtypeDao perfPtypeDao;
    @Autowired private PerfGroupDao perfGroupDao;
    @Autowired private PerfRaterGroupDao perfRaterGroupDao;
    @Autowired private PerfGitemDao perfGitemDao;
    @Autowired private PerfEunitDao perfEunitDao;
    @Autowired private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Autowired private PerfRruleDao perfRruleDao;
    @Autowired private PerfIndicatorDao perfIndicatorDao;
    @Autowired private PerfIvalueDao perfIvalueDao;
    @Autowired private PerfItypeDao perfItypeDao;
    @Autowired private PerfTargetDao perfTargetDao;
    @Autowired private PerfTdataDao perfTdataDao;
    @Autowired private PerfTdataGroupDao perfTdataGroupDao;
    @Value("${farm2.conf.server.version:unknown}")
    private String serverVersion;

    /** 装配过程中的可恢复告警（硬阻断直接抛异常不入此列） */
    private final List<String> warnings = new ArrayList<>();

    /**
     * 导出预检：与实际下载共用 {@link #assemble} 同一装配结果，摘要/警告口径完全一致。
     * 硬阻断（不支持的单元类型/歧义路径/闭包缺失）照常抛出，前端据此不打开预检窗。
     */
    public org.farm2.perf.dto.package_dto.PerfPackagePreviewDto preview(String projectId) {
        Map<String, Object> pkg = assemble(projectId);
        org.farm2.perf.dto.package_dto.PerfPackagePreviewDto dto =
                new org.farm2.perf.dto.package_dto.PerfPackagePreviewDto();
        Map<String, Object> manifest = (Map<String, Object>) pkg.get(PerfPackageFormat.MANIFEST);
        dto.setProkey((String) manifest.get("sourceProkey"));
        dto.setName((String) manifest.get("sourceName"));
        dto.setSuggestedFilename(dto.getProkey() + "-"
                + org.farm2.tools.time.FarmTimeTool.getTimeDate14().substring(0, 8) + ".json");

        org.farm2.perf.dto.package_dto.PerfPackagePreviewDto.Summary s =
                new org.farm2.perf.dto.package_dto.PerfPackagePreviewDto.Summary();
        s.setGroups(sizeOf(pkg.get(PerfPackageFormat.GROUPS)));
        s.setRaterGroups(sizeOf(pkg.get(PerfPackageFormat.RATER_GROUPS)));
        s.setGitems(sizeOf(pkg.get(PerfPackageFormat.GITEMS)));
        s.setUnits(sizeOf(pkg.get(PerfPackageFormat.UNITS)));
        s.setRefLines(sizeOf(pkg.get(PerfPackageFormat.REF_LINES)));
        s.setRules(sizeOf(pkg.get(PerfPackageFormat.RULES)));
        List<Map<String, Object>> indicators = (List<Map<String, Object>>) pkg.get(PerfPackageFormat.INDICATORS);
        s.setIndicators(indicators.size());
        s.setClosureIndicators((int) indicators.stream().filter(i -> Boolean.TRUE.equals(i.get("closure"))).count());
        s.setTestDataSets(countTestDataSets(projectId));
        dto.setSummary(s);

        Map<String, Object> diag = (Map<String, Object>) pkg.get(PerfPackageFormat.DIAGNOSTICS);
        dto.setWarnings((List<String>) diag.getOrDefault("warnings", List.of()));
        return dto;
    }

    private static int sizeOf(Object segment) {
        return segment instanceof List<?> list ? list.size() : 0;
    }

    /** 装配方案包（不含试算测试数据）；任何异常抛出时响应尚未提交，全局处理器可正常转错误 JSON */
    public Map<String, Object> assemble(String projectId) {
        return assemble(projectId, false);
    }

    /**
     * 装配方案包。
     *
     * @param includeTestData true=携带试算测试数据段（DATAJSON 内 ID 翻译为业务键，人员档案剥离 HR 字段）
     */
    public Map<String, Object> assemble(String projectId, boolean includeTestData) {
        warnings.clear();
        PerfProject project = perfProjectDao.findById(projectId);
        if (project == null || "9".equals(project.getState())) {
            throw new RuntimeException("考核项目不存在或已删除:" + projectId);
        }
        List<PerfGroup> groups = perfGroupDao.findAllByProject(projectId);
        List<PerfRaterGroup> raterGroups = perfRaterGroupDao.findByProject(projectId);
        List<PerfGitem> gitems = perfGitemDao.findAllByProject(projectId);
        List<PerfEunit> units = perfEunitDao.findAllByProject(projectId);
        List<PerfGroupRefproject> refLines = perfGroupRefprojectDao.findAllByProject(projectId);
        List<PerfRrule> rules = perfRruleDao.findByProject(projectId);

        //硬阻断关口①：不支持的评价单元类型（3 岗位/4 职务/5 指定人/7 数据提取）
        rejectUnsupportedUnitTypes(units);

        //映射账：库 ID→业务键
        Map<String, String> groupGrpkey = new HashMap<>();
        for (PerfGroup g : groups) {
            groupGrpkey.put(g.getId(), g.getGrpkey());
        }
        Map<String, String> gitemIndkey = new HashMap<>();
        for (PerfGitem gi : gitems) {
            PerfIndicator ind = perfIndicatorDao.findById(gi.getIndid());
            if (ind == null || "9".equals(ind.getState())) {
                throw new RuntimeException("挂接引用的指标不存在或已删除（指标 ID:" + gi.getIndid() + "）");
            }
            gitemIndkey.put(gi.getId(), ind.getIndkey());
        }
        Map<String, String> raterGroupName = new HashMap<>();
        for (PerfRaterGroup rg : raterGroups) {
            raterGroupName.put(rg.getId(), rg.getName());
        }
        //被引项目 ID→PROKEY（引用行+PARAMJSON 两处来源）
        Set<String> refProjectIds = new LinkedHashSet<>();
        for (PerfGroupRefproject r : refLines) {
            refProjectIds.add(r.getRefprojectid());
        }
        for (PerfGroup g : groups) {
            collectParamProjectIds(g.getParamjson(), refProjectIds);
        }
        Map<String, String> refProjectProkey = new HashMap<>();
        for (String pid : refProjectIds) {
            PerfProject ref = perfProjectDao.findById(pid);
            if (ref == null || "9".equals(ref.getState())) {
                warnings.add("被引用项目已删除（ID:" + pid + "），相关引用参数/引用行导入后需重新指定");
            } else {
                refProjectProkey.put(pid, ref.getProkey());
            }
        }

        //名称路径素材（树全量内存化；歧义路径硬阻断）
        TreePaths itypePaths = buildTreePaths(perfItypeDao.findAllEnabled(),
                PerfItype::getId, PerfItype::getParentid, PerfItype::getName, "指标分类");
        TreePaths targetPaths = buildTreePaths(perfTargetDao.findAllForMap(),
                PerfTarget::getId, PerfTarget::getParentid, PerfTarget::getName, "战略目标");
        TreePaths ptypePaths = buildTreePaths(perfPtypeDao.findAllEnabled(),
                PerfPtype::getId, PerfPtype::getParentid, PerfPtype::getName, "项目分类");

        //指标闭包（挂接指标+scoreformula 跨指标传递依赖）
        Set<String> closureIndids = collectIndicatorClosure(gitems);
        List<PerfIndicator> indicators = new ArrayList<>();
        for (String indid : closureIndids) {
            indicators.add(perfIndicatorDao.findById(indid));
        }

        Map<String, Object> pkg = new LinkedHashMap<>();
        pkg.put(PerfPackageFormat.MANIFEST, buildManifest(project));
        pkg.put(PerfPackageFormat.PROJECT, buildProject(project));
        pkg.put(PerfPackageFormat.PTYPE_PATH, ptypePaths.pathOf(project.getCategoryid()));
        pkg.put(PerfPackageFormat.GROUPS, buildGroups(groups, groupGrpkey, project, refProjectProkey));
        pkg.put(PerfPackageFormat.RATER_GROUPS, buildRaterGroups(raterGroups));
        pkg.put(PerfPackageFormat.GITEMS, buildGitems(gitems, groupGrpkey, gitemIndkey));
        pkg.put(PerfPackageFormat.UNITS, buildUnits(units, groupGrpkey, gitemIndkey, raterGroupName));
        pkg.put(PerfPackageFormat.REF_LINES, buildRefLines(refLines, groupGrpkey, refProjectProkey));
        pkg.put(PerfPackageFormat.RULES, buildRules(rules));
        pkg.put(PerfPackageFormat.INDICATORS, buildIndicators(indicators, gitems, itypePaths, targetPaths));
        if (includeTestData) {
            Map<String, String> unitIdToUnitkey = new HashMap<>();
            for (PerfEunit u : units) {
                unitIdToUnitkey.put(u.getId(), u.getUnitkey());
            }
            pkg.put(PerfPackageFormat.TEST_DATA,
                    buildTestData(project.getId(), groupGrpkey, unitIdToUnitkey, gitemIndkey));
        }

        //自洽校验（与导入端同一规则源）：包内引用不闭合即坏包，预检/导出同一关口，坏包不产出
        List<org.farm2.perf.utils.PerfPackageIssue> structureErrors =
                org.farm2.perf.utils.PerfPackageStructureValidator.validate(pkg);
        if (!structureErrors.isEmpty()) {
            throw new RuntimeException("方案包自洽校验失败：" + structureErrors.get(0).message());
        }

        //零泄漏闸分段：主体段零容忍硬阻断；测试数据段允许漂移残留（源项目残票），降级为警告。
        //在副本上剔除 testData 检测，不得 remove+put 原包——键序变化会破坏完整性指纹。
        Object testDataNode = pkg.get(PerfPackageFormat.TEST_DATA);
        Map<String, Object> mainOnly = new LinkedHashMap<>(pkg);
        mainOnly.remove(PerfPackageFormat.TEST_DATA);
        Matcher m = HEX32.matcher(JSON.toJSONString(mainOnly));
        if (m.find()) {
            throw new RuntimeException("方案包存在未翻译的库内 ID（" + m.group() + "），导出中止，请联系管理员补全引用清单");
        }
        if (testDataNode != null) {
            Set<String> leaked = new HashSet<>();
            Matcher tm = HEX32.matcher(JSON.toJSONString(testDataNode));
            while (tm.find()) {
                leaked.add(tm.group());
            }
            if (!leaked.isEmpty()) {
                warnings.add("测试数据存在 " + leaked.size()
                        + " 处源项目已失效的引用，导入后试算将提示偏差，不影响方案本体导入");
            }
        }

        pkg.put(PerfPackageFormat.DIAGNOSTICS, Map.of("warnings", new ArrayList<>(warnings)));

        //完整性指纹最后写入：对不含指纹的成品包算 SHA-256+段数量，导入端同规则核验
        org.farm2.perf.utils.PerfPackageIntegrity.sign(pkg);
        return pkg;
    }

    /*--------------------------------- 白名单关口 ---------------------------------*/

    /** 评价单元类型白名单：3/4/5/7 型绑定岗位/职务/人员/注册表等客户环境，v1 硬阻断 */
    private void rejectUnsupportedUnitTypes(List<PerfEunit> units) {
        List<String> blocked = new ArrayList<>();
        for (PerfEunit u : units) {
            if (!SUPPORTED_EVAL_TYPES.contains(u.getEvaltype())) {
                blocked.add("单元「" + u.getName() + "」类型=" + evalTypeName(u.getEvaltype()));
            }
        }
        if (!blocked.isEmpty()) {
            throw new RuntimeException("方案包 v1 仅支持本人/直属上级/360 评价组三类评价单元，"
                    + "以下单元绑定了岗位/职务/人员/数据注册表等环境数据，请先在源项目改造后再导出："
                    + String.join("；", blocked));
        }
    }

    private String evalTypeName(String evaltype) {
        return switch (evaltype) {
            case "1" -> "本人";
            case "2" -> "直属上级";
            case "3" -> "上级某岗位";
            case "4" -> "上级某职务";
            case "5" -> "指定人";
            case "6" -> "360评价组";
            case "7" -> "数据提取";
            default -> "未知(" + evaltype + ")";
        };
    }

    /*--------------------------------- 段装配 ---------------------------------*/

    private Map<String, Object> buildManifest(PerfProject project) {
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("formatVersion", PerfPackageFormat.PACKAGE_FORMAT_VERSION);
        manifest.put("exportedAt", org.farm2.tools.time.FarmTimeTool.getTimeDate14());
        manifest.put("sourceProkey", project.getProkey());
        manifest.put("sourceName", project.getName());
        manifest.put("serverVersion", serverVersion);
        return manifest;
    }

    private Map<String, Object> buildProject(PerfProject p) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("prokey", p.getProkey());
        out.put("name", p.getName());
        //v1 去环境化：考核范围不导出（导入后默认全员，由管理员重新圈定）
        out.put("postscope", null);
        out.put("cycletype", p.getCycletype());
        out.put("cycleanchor", p.getCycleanchor());
        out.put("nograde", p.getNograde());
        out.put("needconfirm", p.getNeedconfirm());
        out.put("needmgrconfirm", p.getNeedmgrconfirm());
        out.put("confirmdays", p.getConfirmdays());
        out.put("gradejson", stripSegmentOrgs(p.getGradejson()));
        out.put("publishdays", p.getPublishdays());
        out.put("appealdays", p.getAppealdays());
        //面谈指定人绑定客户账号，剥离为不指定模式
        if ("2".equals(p.getInterviewmode())) {
            warnings.add("面谈指定人（" + StringUtils.defaultIfBlank(p.getInterviewname(), p.getInterviewkey())
                    + "）绑定源系统账号，导出已剥离，导入后需重新指定");
        }
        out.put("interviewmode", "0");
        out.put("interviewkey", null);
        out.put("interviewname", null);
        out.put("warnjson", p.getWarnjson());
        return out;
    }

    /**
     * 分段机构是机构 ID 绑定：distScope=2/4 时 segmentOrgs 必填，剥离数组的同时
     * 必须把分布范围重置为 1 全体，否则导入端保存闸不通过；distScope 其他值仅清数组。
     */
    private String stripSegmentOrgs(String gradejson) {
        if (StringUtils.isBlank(gradejson)) {
            return gradejson;
        }
        JSONObject o;
        try {
            o = JSON.parseObject(gradejson);
        } catch (Exception e) {
            throw new RuntimeException("等次配置信封不是合法 JSON，源数据可能已损坏");
        }
        JSONArray segmentOrgs = o.getJSONArray("segmentOrgs");
        if (segmentOrgs == null || segmentOrgs.isEmpty()) {
            return gradejson;
        }
        String distScope = o.getString("distScope");
        if ("2".equals(distScope) || "4".equals(distScope)) {
            warnings.add("等次分布范围原按机构分段（distScope=" + distScope
                    + "），机构绑定已剥离并重置为全体分段，导入后需重新配置分段机构");
            o.put("distScope", "1");
        }
        o.put("segmentOrgs", new JSONArray());
        return JSON.toJSONString(o);
    }

    private List<Map<String, Object>> buildGroups(List<PerfGroup> groups, Map<String, String> groupGrpkey,
                                                  PerfProject project, Map<String, String> refProjectProkey) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (PerfGroup g : groups) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("grpkey", g.getGrpkey());
            row.put("parentGrpkey", NONE.equals(g.getParentid()) ? NONE : groupGrpkey.get(g.getParentid()));
            row.put("name", g.getName());
            row.put("grouptype", g.getGrouptype());
            row.put("weight", g.getWeight());
            row.put("maxscore", g.getMaxscore());
            row.put("minscore", g.getMinscore());
            row.put("capplus", g.getCapplus());
            row.put("capminus", g.getCapminus());
            row.put("initscore", g.getInitscore());
            row.put("formula", g.getFormula());
            row.put("childaggr", g.getChildaggr());
            row.put("refgroups", g.getRefgroups());//grpkey 数组，本就是业务键
            row.put("paramjson", PerfPackageRefTranslator.rewriteParamJson(
                    g.getParamjson(), refProjectProkey::get, project.getId(), project.getProkey()));
            row.put("sortcode", g.getSortcode());
            out.add(row);
        }
        return out;
    }

    private List<Map<String, Object>> buildRaterGroups(List<PerfRaterGroup> raterGroups) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (PerfRaterGroup rg : raterGroups) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", rg.getName());//项目内 uk，组锚
            //v1 去环境化：候选范围 SCOPEJSON 不导出，导入后为空壳组由管理员重配候选人
            row.put("pickmode", rg.getPickmode());
            row.put("ratercount", rg.getRatercount());
            row.put("minrater", rg.getMinrater());
            row.put("sortcode", rg.getSortcode());
            out.add(row);
        }
        return out;
    }

    private List<Map<String, Object>> buildGitems(List<PerfGitem> gitems, Map<String, String> groupGrpkey,
                                                  Map<String, String> gitemIndkey) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (PerfGitem gi : gitems) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("grpkey", groupGrpkey.get(gi.getGroupid()));
            row.put("indkey", gitemIndkey.get(gi.getId()));
            row.put("weight", gi.getWeight());
            row.put("dynamicadd", gi.getDynamicadd());
            row.put("aggrfunc", gi.getAggrfunc());
            row.put("targetjson", gi.getTargetjson());//valuekey 业务键
            row.put("mapjson", gi.getMapjson());//valuekey/选项 value 业务键
            row.put("veto", gi.getVeto());
            row.put("vetojson", PerfPackageRefTranslator.rewriteVetojson(gi.getVetojson(), groupGrpkey::get));
            row.put("scoreformula", gi.getScoreformula());
            row.put("sortcode", gi.getSortcode());
            out.add(row);
        }
        return out;
    }

    private List<Map<String, Object>> buildUnits(List<PerfEunit> units, Map<String, String> groupGrpkey,
                                                 Map<String, String> gitemIndkey,
                                                 Map<String, String> raterGroupName) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (PerfEunit u : units) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("grpkey", groupGrpkey.get(u.getGroupid()));
            row.put("unitkey", u.getUnitkey());
            row.put("name", u.getName());
            row.put("evaltype", u.getEvaltype());
            row.put("evalref", PerfPackageRefTranslator.rewriteEvalRef(u.getEvaltype(), u.getEvalref(),
                    raterGroupName::get, gitemIndkey::get));
            detectRaterNameDrift(u, raterGroupName);
            row.put("failsafe", u.getFailsafe());
            row.put("showunits", u.getShowunits());//unitkey 数组
            row.put("unitaggr", u.getUnitaggr());
            row.put("itemagg", u.getItemagg());
            row.put("formulaItem", u.getFormulaItem());
            row.put("anonymous", u.getAnonymous());
            row.put("weight", u.getWeight());
            row.put("ratablejson", PerfPackageRefTranslator.rewriteGitemKeyedJson(
                    u.getRatablejson(), gitemIndkey::get, "字段级共填配置"));
            row.put("showvaluejson", PerfPackageRefTranslator.rewriteGitemKeyedJson(
                    u.getShowvaluejson(), gitemIndkey::get, "回显字段配置"));
            row.put("showrowlock", u.getShowrowlock());
            row.put("windjson", u.getWindjson());
            row.put("sortcode", u.getSortcode());
            out.add(row);
        }
        return out;
    }

    /** 6 型 EVALREF 内嵌组名快照与组表当前名不一致时告警（改名不回写快照） */
    private void detectRaterNameDrift(PerfEunit u, Map<String, String> raterGroupName) {
        if (!"6".equals(u.getEvaltype()) || StringUtils.isBlank(u.getEvalref())
                || NONE.equals(u.getEvalref().trim())) {
            return;
        }
        try {
            JSONObject o = JSON.parseObject(u.getEvalref());
            String current = raterGroupName.get(o.getString("raterGroupId"));
            String snapshot = o.getString("name");
            if (current != null && snapshot != null && !current.equals(snapshot)) {
                warnings.add("360 评价人组已改名（快照「" + snapshot + "」→当前「" + current
                        + "」），单元「" + u.getName() + "」导出按当前名锚定");
            }
        } catch (Exception ignored) {
            //坏形状由翻译器/保存闸拦截，这里不重复报错
        }
    }

    private List<Map<String, Object>> buildRefLines(List<PerfGroupRefproject> refLines,
                                                    Map<String, String> groupGrpkey,
                                                    Map<String, String> refProjectProkey) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (PerfGroupRefproject r : refLines) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("grpkey", groupGrpkey.get(r.getGroupid()));
            row.put("refProkey", refProjectProkey.get(r.getRefprojectid()));//缺失=null+诊断告警
            row.put("instaggr", r.getInstaggr());
            row.put("missingpolicy", r.getMissingpolicy());
            row.put("weight", r.getWeight());
            row.put("sortcode", r.getSortcode());
            out.add(row);
        }
        return out;
    }

    private List<Map<String, Object>> buildRules(List<PerfRrule> rules) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (PerfRrule r : rules) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("grade", r.getGrade());//等次 key 随 GRADEJSON 走
            row.put("triggertype", r.getTriggertype());
            row.put("trignum", r.getTrignum());
            row.put("actiontype", r.getActiontype());//事件身份串，导入端核对事件目录
            row.put("parasjson", r.getParasjson());
            row.put("sortcode", r.getSortcode());
            out.add(row);
        }
        return out;
    }

    private List<Map<String, Object>> buildIndicators(List<PerfIndicator> indicators, List<PerfGitem> gitems,
                                                      TreePaths itypePaths, TreePaths targetPaths) {
        Set<String> directIndids = new HashSet<>();
        for (PerfGitem gi : gitems) {
            directIndids.add(gi.getIndid());
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (PerfIndicator ind : indicators) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("indkey", ind.getIndkey());
            row.put("name", ind.getName());
            row.put("targetPath", NONE.equals(ind.getTargetid()) ? null : targetPaths.pathOf(ind.getTargetid()));
            row.put("scoreformula", ind.getScoreformula());
            row.put("tags", ind.getTags());
            row.put("content", ind.getContent());
            row.put("closure", !directIndids.contains(ind.getId()));//闭包带入标记
            List<String> typePaths = new ArrayList<>();
            for (String typeId : perfIndicatorDao.findRelTypeids(ind.getId())) {
                typePaths.add(itypePaths.pathOf(typeId));
            }
            row.put("itypePaths", typePaths);
            List<Map<String, Object>> values = new ArrayList<>();
            for (PerfIvalue v : perfIvalueDao.findByIndid(ind.getId())) {
                Map<String, Object> vrow = new LinkedHashMap<>();
                vrow.put("valuekey", v.getValuekey());
                vrow.put("name", v.getName());
                vrow.put("valuetype", v.getValuetype());
                vrow.put("minval", v.getMinval());
                vrow.put("maxval", v.getMaxval());
                vrow.put("scale", v.getScale());
                vrow.put("unit", v.getUnit());
                vrow.put("options", v.getOptions());
                vrow.put("exnames", v.getExnames());
                vrow.put("isrequired", v.getIsrequired());
                vrow.put("isassist", v.getIsassist());
                vrow.put("inputtip", v.getInputtip());
                vrow.put("validlen", v.getValidlen());
                vrow.put("sortcode", v.getSortcode());
                values.add(vrow);
            }
            row.put("values", values);
            out.add(row);
        }
        return out;
    }

    /*--------------------------------- 试算测试数据（可选段） ---------------------------------*/

    /** 项目内测试套数量（预检展示用，不依赖 includeTestData 开关） */
    public int countTestDataSets(String projectId) {
        return perfTdataDao.findByProject(projectId).size();
    }

    /**
     * 测试数据导出：套（套名/排序/人员档案[剥离 HR 字段]/引用参数值）+ 组行，
     * 组行 DATAJSON 内组/单元/挂接 ID 翻译为 grpkey/unitkey/indkey；不含行戳、不含启用状态。
     */
    private List<Map<String, Object>> buildTestData(String projectId, Map<String, String> groupIdToGrpkey,
                                                    Map<String, String> unitIdToUnitkey,
                                                    Map<String, String> gitemIdToIndkey) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (PerfTdata set : perfTdataDao.findByProject(projectId)) {
            Map<String, Object> setRow = new LinkedHashMap<>();
            setRow.put("setname", set.getSetname());
            setRow.put("sortcode", set.getSortcode());
            setRow.put("personjson",
                    PerfPackageRefTranslator.stripPersonHrFields(set.getPersonjson()));
            setRow.put("paramvals", set.getParamvals());//键=被引 PROKEY，业务键原样
            List<Map<String, Object>> groupRows = new ArrayList<>();
            for (PerfTdataGroup tg : perfTdataGroupDao.findByTdataId(set.getId())) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("grpkey", groupIdToGrpkey.get(tg.getGroupid()));
                row.put("dataJson", PerfPackageRefTranslator.rewriteTdataForExport(
                        tg.getDatajson(), groupIdToGrpkey, unitIdToUnitkey, gitemIdToIndkey));
                groupRows.add(row);
            }
            setRow.put("groups", groupRows);
            out.add(setRow);
        }
        return out;
    }

    /*--------------------------------- 指标闭包 ---------------------------------*/

    /** 挂接指标起始，沿 scoreformula 五段式坐标做传递闭包；INDKEY 解析不到=硬阻断 */
    private Set<String> collectIndicatorClosure(List<PerfGitem> gitems) {
        Set<String> visitedIndkeys = new HashSet<>();
        Set<String> resultIds = new LinkedHashSet<>();
        List<PerfIndicator> queue = new ArrayList<>();
        for (PerfGitem gi : gitems) {
            PerfIndicator ind = perfIndicatorDao.findById(gi.getIndid());
            if (ind != null && visitedIndkeys.add(ind.getIndkey())) {
                queue.add(ind);
                resultIds.add(ind.getId());
            }
        }
        while (!queue.isEmpty()) {
            PerfIndicator cur = queue.remove(0);
            if (StringUtils.isBlank(cur.getScoreformula())) {
                continue;
            }
            Matcher m = PerfFormulaUtils.SCOREFORMULA_ITEM_REF.matcher(cur.getScoreformula());
            while (m.find()) {
                String[] segs = m.group(1).split("\\.");
                String refIndkey = segs[0];
                if (visitedIndkeys.contains(refIndkey)) {
                    continue;
                }
                PerfIndicator ref = perfIndicatorDao.findByIndkey(refIndkey);
                if (ref == null || "9".equals(ref.getState())) {
                    throw new RuntimeException("指标「" + cur.getIndkey() + "」的得分公式引用了不存在的指标「"
                            + refIndkey + "」，请先在指标库补齐后再导出");
                }
                visitedIndkeys.add(refIndkey);
                resultIds.add(ref.getId());
                queue.add(ref);
            }
        }
        return resultIds;
    }

    /*--------------------------------- 树路径与歧义扫描 ---------------------------------*/

    /**
     * 树全量内存化，拼根→叶名称路径；同级重名导致路径重复即硬阻断（静默错挂比报错更糟）。
     * parentid 链断裂的实体按根处理并告警。
     */
    private <T> TreePaths buildTreePaths(List<T> all, java.util.function.Function<T, String> idFn,
                                         java.util.function.Function<T, String> parentFn,
                                         java.util.function.Function<T, String> nameFn, String label) {
        Map<String, T> byId = new LinkedHashMap<>();
        for (T t : all) {
            byId.put(idFn.apply(t), t);
        }
        Map<String, String> paths = new HashMap<>();
        Set<String> seenPaths = new HashSet<>();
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
            if (cur == null) {
                warnings.add(label + "「" + nameFn.apply(t) + "」父级缺失，路径按当前节点起算");
            }
            String path = String.join(PATH_SEP, chain);
            if (!seenPaths.add(path)) {
                throw new RuntimeException(label + "存在同名路径「" + path + "」，跨库导入无法唯一判定，"
                        + "请先在系统内重命名消除歧义后再导出");
            }
            paths.put(idFn.apply(t), path);
        }
        return new TreePaths(paths);
    }

    /*--------------------------------- 小工具 ---------------------------------*/

    private void collectParamProjectIds(String paramJson, Set<String> sink) {
        if (StringUtils.isBlank(paramJson)) {
            return;
        }
        try {
            JSONArray arr = JSON.parseArray(paramJson);
            for (int i = 0; i < arr.size(); i++) {
                String pid = arr.getJSONObject(i).getString("refprojectid");
                if (StringUtils.isNotBlank(pid)) {
                    sink.add(pid);
                }
            }
        } catch (Exception e) {
            throw new RuntimeException("引用参数不是合法 JSON 数组，源数据可能已损坏");
        }
    }

    private record TreePaths(Map<String, String> paths) {
        String pathOf(String id) {
            if (id == null || NONE.equals(id)) {
                return null;
            }
            return paths.get(id);
        }
    }
}
