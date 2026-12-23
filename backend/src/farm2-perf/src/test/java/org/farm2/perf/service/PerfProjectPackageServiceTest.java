package org.farm2.perf.service;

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
import org.farm2.perf.dto.package_dto.PerfPackagePreviewDto;
import org.farm2.perf.service.impl.PerfProjectPackageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * PerfProjectPackageService 装配器测试（v1 纯模板口径）：
 * 环境绑定字段剥离、不支持单元硬阻断、分段机构重置、闭包、歧义路径、零 ID 泄漏。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfProjectPackageServiceTest {

    private static final Pattern HEX32 = Pattern.compile("(?<![0-9a-f])[0-9a-f]{32}(?![0-9a-f])");

    @Mock private PerfProjectDao perfProjectDao;
    @Mock private PerfPtypeDao perfPtypeDao;
    @Mock private PerfGroupDao perfGroupDao;
    @Mock private PerfRaterGroupDao perfRaterGroupDao;
    @Mock private PerfGitemDao perfGitemDao;
    @Mock private PerfEunitDao perfEunitDao;
    @Mock private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Mock private PerfRruleDao perfRruleDao;
    @Mock private PerfIndicatorDao perfIndicatorDao;
    @Mock private PerfIvalueDao perfIvalueDao;
    @Mock private PerfItypeDao perfItypeDao;
    @Mock private PerfTargetDao perfTargetDao;
    @Mock private PerfTdataDao perfTdataDao;
    @Mock private PerfTdataGroupDao perfTdataGroupDao;

    @InjectMocks
    private PerfProjectPackageService service;

    private static final String PID = "11111111111111111111111111111111";
    private static final String G_ROOT = "22222222222222222222222222222222";
    private static final String G_EVAL = "33333333333333333333333333333333";
    private static final String GI1 = "44444444444444444444444444444444";
    private static final String IND1 = "55555555555555555555555555555555";
    private static final String IND2 = "66666666666666666666666666666666";
    private static final String RG1 = "77777777777777777777777777777777";

    @BeforeEach
    void stubFixture() {
        PerfProject project = new PerfProject();
        project.setId(PID);
        project.setState("1");
        project.setProkey("sales_kpi");
        project.setName("销售考核");
        project.setCategoryid("NONE");
        project.setCycletype("2");
        project.setNograde("1");
        project.setGradejson("{\"grades\":[],\"gradeTree\":[]}");
        //考核范围本就不应导出，给个非空值验证被剥离
        project.setPostscope("{\"orgs\":[{\"id\":\"o1\",\"name\":\"销售部\"}]}");
        //面谈指定人验证被剥离
        project.setInterviewmode("2");
        project.setInterviewkey("bosszhang");
        project.setInterviewname("张总");
        when(perfProjectDao.findById(PID)).thenReturn(project);

        PerfGroup root = group(G_ROOT, "NONE", "g001", "总分", "1");
        PerfGroup eval = group(G_EVAL, G_ROOT, "g002", "互评组", "2");
        when(perfGroupDao.findAllByProject(PID)).thenReturn(List.of(root, eval));

        //360 组带候选范围，验证 SCOPEJSON 不进包
        PerfRaterGroup rg = new PerfRaterGroup();
        rg.setId(RG1);
        rg.setState("1");
        rg.setProjectid(PID);
        rg.setName("360 组");
        rg.setScopejson("{\"users\":[\"lisi\"]}");
        rg.setPickmode("1");
        rg.setRatercount(3);
        rg.setMinrater(2);
        rg.setSortcode(1);
        when(perfRaterGroupDao.findByProject(PID)).thenReturn(List.of(rg));

        PerfGitem gi = new PerfGitem();
        gi.setId(GI1);
        gi.setState("1");
        gi.setProjectid(PID);
        gi.setGroupid(G_EVAL);
        gi.setIndid(IND1);
        gi.setVeto("1");
        gi.setVetojson("{\"trigger\":{\"type\":\"number\",\"valueKey\":\"v1\",\"min\":60},"
                + "\"action\":{\"scope\":\"" + G_ROOT + "\",\"op\":\"add\",\"value\":-5},\"review\":false}");
        gi.setSortcode(1);
        //库公式故意跨引未同组挂接的 i002，仅供闭包导出测试；实际生效的覆盖公式自引 v1，
        //因此方案自洽校验按“覆盖优先”不会把这条被遮蔽的库公式当成运行期坏配置。
        gi.setScoreformula("{grp.unit.item.i001.v1}");
        when(perfGitemDao.findAllByProject(PID)).thenReturn(List.of(gi));

        PerfIndicator ind1 = indicator(IND1, "i001", null);
        ind1.setScoreformula("{grp.unit.item.i002.v1}");//闭包引用 i002
        PerfIndicator ind2 = indicator(IND2, "i002", null);
        when(perfIndicatorDao.findById(IND1)).thenReturn(ind1);
        when(perfIndicatorDao.findById(IND2)).thenReturn(ind2);
        when(perfIndicatorDao.findByIndkey("i001")).thenReturn(ind1);
        when(perfIndicatorDao.findByIndkey("i002")).thenReturn(ind2);
        when(perfIndicatorDao.findRelTypeids(any())).thenReturn(List.of());

        PerfIvalue v = new PerfIvalue();
        v.setValuekey("v1");
        v.setName("得分");
        v.setValuetype("3");
        v.setSortcode(1);
        when(perfIvalueDao.findByIndid(any())).thenReturn(List.of(v));

        //仅白名单三型：1 本人、2 直属上级、6 360 组
        when(perfEunitDao.findAllByProject(PID)).thenReturn(List.of(
                unit("u1", "u001", "1", "NONE"),
                unit("u2", "u002", "2", "NONE"),
                unit("u3", "u003", "6",
                        "{\"raterGroupId\":\"" + RG1 + "\",\"name\":\"360 组\"}")));

        PerfGroupRefproject refLine = new PerfGroupRefproject();
        refLine.setId("refline00000000000000000000000001");
        refLine.setState("1");
        refLine.setProjectid(PID);
        refLine.setGroupid(G_EVAL);
        refLine.setRefprojectid("refproj00000000000000000000000004");
        refLine.setInstaggr("avg");
        refLine.setMissingpolicy("skip");
        refLine.setSortcode(1);
        when(perfGroupRefprojectDao.findAllByProject(PID)).thenReturn(List.of(refLine));
        PerfProject refProject = new PerfProject();
        refProject.setId("refproj00000000000000000000000004");
        refProject.setState("1");
        refProject.setProkey("other_pro");
        when(perfProjectDao.findById("refproj00000000000000000000000004")).thenReturn(refProject);

        PerfRrule rule = new PerfRrule();
        rule.setId("rule0000000000000000000000000001");
        rule.setState("1");
        rule.setProjectid(PID);
        rule.setGrade("A");
        rule.setTriggertype("1");
        rule.setActiontype("SYSTEM.NOTIFY");
        rule.setSortcode(1);
        when(perfRruleDao.findByProject(PID)).thenReturn(List.of(rule));

        when(perfItypeDao.findAllEnabled()).thenReturn(List.of());
        when(perfTargetDao.findAllForMap()).thenReturn(List.of());
        when(perfPtypeDao.findAllEnabled()).thenReturn(List.of());
    }

    private PerfGroup group(String id, String parent, String grpkey, String name, String type) {
        PerfGroup g = new PerfGroup();
        g.setId(id);
        g.setState("1");
        g.setProjectid(PID);
        g.setParentid(parent);
        g.setTreecode(id);
        g.setGrpkey(grpkey);
        g.setName(name);
        g.setGrouptype(type);
        g.setInitscore(java.math.BigDecimal.ZERO);
        g.setChildaggr("weighted_sum");
        g.setSortcode(1);
        return g;
    }

    private PerfIndicator indicator(String id, String indkey, String targetId) {
        PerfIndicator ind = new PerfIndicator();
        ind.setId(id);
        ind.setState("1");
        ind.setIndkey(indkey);
        ind.setName("指标" + indkey);
        ind.setTargetid(targetId);
        return ind;
    }

    private PerfEunit unit(String id, String unitkey, String evaltype, String evalref) {
        PerfEunit u = new PerfEunit();
        u.setId(id);
        u.setState("1");
        u.setProjectid(PID);
        u.setGroupid(G_EVAL);
        u.setUnitkey(unitkey);
        u.setName("单元" + unitkey);
        u.setEvaltype(evaltype);
        u.setEvalref(evalref);
        u.setFailsafe("1");
        u.setUnitaggr("avg");
        u.setItemagg("weighted_sum");
        u.setAnonymous("0");
        u.setSortcode(1);
        return u;
    }

    @Test
    void assemblePureTemplateStripsEnvironmentBindingsWithZeroIdLeak() {
        Map<String, Object> pkg = service.assemble(PID);
        String serialized = com.alibaba.fastjson2.JSON.toJSONString(pkg);
        assertFalse(HEX32.matcher(serialized).find(), "方案包残留库内 ID:" + serialized);

        //环境绑定段整体不存在
        assertFalse(pkg.containsKey("externalRefs"), "v1 无 externalRefs 段");
        assertFalse(pkg.containsKey("dataRegisters"), "v1 无 dataRegisters 段");

        //项目段：考核范围/面谈指定人剥离
        Map<String, Object> pj = (Map<String, Object>) pkg.get(PerfPackageFormat.PROJECT);
        assertNull(pj.get("postscope"));
        assertEquals("0", pj.get("interviewmode"));
        assertNull(pj.get("interviewkey"));
        assertNull(pj.get("interviewname"));

        //360 组：无候选范围键
        List<Map<String, Object>> rgs = (List<Map<String, Object>>) pkg.get(PerfPackageFormat.RATER_GROUPS);
        assertFalse(rgs.get(0).containsKey("scopejson"));
        assertEquals("360 组", rgs.get(0).get("name"));

        //单元仅白名单三型，6 型按组名锚定
        List<Map<String, Object>> units = (List<Map<String, Object>>) pkg.get(PerfPackageFormat.UNITS);
        assertEquals(3, units.size());
        Map<String, Object> u6 = units.stream().filter(u -> "u003".equals(u.get("unitkey"))).findFirst().orElseThrow();
        assertEquals("360 组",
                com.alibaba.fastjson2.JSON.parseObject((String) u6.get("evalref")).getString("raterGroupName"));

        //VETO 作用域翻 grpkey、引用行翻 PROKEY
        List<Map<String, Object>> gitems = (List<Map<String, Object>>) pkg.get(PerfPackageFormat.GITEMS);
        assertTrue(((String) gitems.get(0).get("vetojson")).contains("g001"));
        List<Map<String, Object>> refs = (List<Map<String, Object>>) pkg.get(PerfPackageFormat.REF_LINES);
        assertEquals("other_pro", refs.get(0).get("refProkey"));

        //闭包：i002 带入并标 closure
        List<Map<String, Object>> indicators = (List<Map<String, Object>>) pkg.get(PerfPackageFormat.INDICATORS);
        Map<String, Object> closure = indicators.stream().filter(i -> "i002".equals(i.get("indkey"))).findFirst().orElseThrow();
        assertEquals(Boolean.TRUE, closure.get("closure"));

        //剥离产生一条面谈警告
        Map<String, Object> diag = (Map<String, Object>) pkg.get(PerfPackageFormat.DIAGNOSTICS);
        List<String> warnings = (List<String>) diag.get("warnings");
        assertTrue(warnings.stream().anyMatch(w -> w.contains("面谈指定人")));
    }

    @Test
    void unsupportedUnitTypesBlockExport() {
        //3/4/5/7 各造一个，逐个验证阻断消息带单元名与类型中文名
        for (String[] spec : new String[][]{
                {"3", "岗位单元", "上级某岗位"}, {"4", "职务单元", "上级某职务"},
                {"5", "指定人单元", "指定人"}, {"7", "取数单元", "数据提取"}}) {
            PerfEunit named = new PerfEunit();
            named.setEvaltype(spec[0]);
            named.setName(spec[1]);
            when(perfEunitDao.findAllByProject(PID)).thenReturn(List.of(named));
            RuntimeException ex = assertThrows(RuntimeException.class, () -> service.assemble(PID));
            assertTrue(ex.getMessage().contains("仅支持本人/直属上级/360 评价组"));
            assertTrue(ex.getMessage().contains(spec[1]) && ex.getMessage().contains(spec[2]),
                    "阻断消息应含单元名与类型:" + ex.getMessage());
        }
    }

    @Test
    void segmentOrgsStrippedAndDistScopeResetToAll() {
        PerfProject project = perfProjectDao.findById(PID);
        project.setNograde("0");
        project.setGradejson("{\"grades\":[],\"distScope\":\"2\","
                + "\"segmentOrgs\":[{\"id\":\"o1\",\"name\":\"销售部\",\"treecode\":\"o1\"}]}");
        Map<String, Object> pkg = service.assemble(PID);
        Map<String, Object> pj = (Map<String, Object>) pkg.get(PerfPackageFormat.PROJECT);
        com.alibaba.fastjson2.JSONObject grade =
                com.alibaba.fastjson2.JSON.parseObject((String) pj.get("gradejson"));
        assertEquals("1", grade.getString("distScope"), "机构分段必须重置为全体");
        assertTrue(grade.getJSONArray("segmentOrgs").isEmpty());
        Map<String, Object> diag = (Map<String, Object>) pkg.get(PerfPackageFormat.DIAGNOSTICS);
        assertTrue(((List<String>) diag.get("warnings")).stream().anyMatch(w -> w.contains("分段")));
        assertFalse(com.alibaba.fastjson2.JSON.toJSONString(pkg).contains("o1"));
    }

    @Test
    void ambiguousTreePathBlocksExport() {
        PerfItype t1 = new PerfItype();
        t1.setId("t100000000000000000000000000001");
        t1.setState("1");
        t1.setParentid("NONE");
        t1.setName("销售类");
        PerfItype t2 = new PerfItype();
        t2.setId("t200000000000000000000000000002");
        t2.setState("1");
        t2.setParentid("NONE");
        t2.setName("销售类");
        when(perfItypeDao.findAllEnabled()).thenReturn(List.of(t1, t2));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.assemble(PID));
        assertTrue(ex.getMessage().contains("同名路径"));
    }

    @Test
    void deletedReferencedProjectGoesToWarnings() {
        when(perfProjectDao.findById("refproj00000000000000000000000004")).thenReturn(null);
        Map<String, Object> pkg = service.assemble(PID);
        Map<String, Object> diag = (Map<String, Object>) pkg.get(PerfPackageFormat.DIAGNOSTICS);
        assertTrue(((List<String>) diag.get("warnings")).stream().anyMatch(w -> w.contains("被引用项目已删除")));
        List<Map<String, Object>> refs = (List<Map<String, Object>>) pkg.get(PerfPackageFormat.REF_LINES);
        assertNull(refs.get(0).get("refProkey"));
    }

    @Test
    void sourceMissingThrows() {
        when(perfProjectDao.findById("gone")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.assemble("gone"));
    }

    @Test
    void previewMatchesAssembleWithTrimmedSummary() {
        PerfPackagePreviewDto preview = service.preview(PID);
        assertEquals("sales_kpi", preview.getProkey());
        assertTrue(preview.getSuggestedFilename().startsWith("sales_kpi-"));
        PerfPackagePreviewDto.Summary s = preview.getSummary();
        assertEquals(2, s.getGroups());
        assertEquals(1, s.getRaterGroups());
        assertEquals(1, s.getGitems());
        assertEquals(3, s.getUnits());
        assertEquals(1, s.getRefLines());
        assertEquals(1, s.getRules());
        assertEquals(2, s.getIndicators());
        assertEquals(1, s.getClosureIndicators());
        //预览警告与装配同源（含面谈剥离警告）
        assertTrue(preview.getWarnings().stream().anyMatch(w -> w.contains("面谈指定人")));
    }

    @Test
    void previewPropagatesBlockingErrors() {
        when(perfEunitDao.findAllByProject(PID)).thenReturn(List.of(
                unit("u7", "u007", "7", "{}")));
        assertThrows(RuntimeException.class, () -> service.preview(PID));
    }

    @Test
    void testDataOptionalAndTranslatedToBusinessKeys() {
        //默认装配不带测试数据
        Map<String, Object> plain = service.assemble(PID);
        assertFalse(plain.containsKey("testData"));

        //构造一套测试数据：组行 DATAJSON 内嵌库 ID
        PerfTdata set = new PerfTdata();
        set.setId("td1-00000000000000000000000000001");
        set.setState("1");
        set.setProjectid(PID);
        set.setSetname("正常场景");
        set.setSortcode(1);
        set.setIsactive("1");
        set.setPersonjson("{\"persons\":[{\"objkey\":\"张三\",\"orgid\":\"o1\",\"postid\":\"p1\"}]}");
        when(perfTdataDao.findByProject(PID)).thenReturn(List.of(set));
        PerfTdataGroup tg = new PerfTdataGroup();
        tg.setId("tg1-00000000000000000000000000001");
        tg.setState("1");
        tg.setTdataid(set.getId());
        tg.setGroupid(G_EVAL);
        tg.setProjectid(PID);
        tg.setDatajson("{\"tickets\":[{\"objkey\":\"张三\",\"groupId\":\"" + G_EVAL
                + "\",\"unitId\":\"u1\","
                + "\"items\":[{\"gitemId\":\"" + GI1 + "\",\"rows\":[]}]}]}");
        when(perfTdataGroupDao.findByTdataId(set.getId())).thenReturn(List.of(tg));

        Map<String, Object> withData = service.assemble(PID, true);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> testData = (List<Map<String, Object>>) withData.get("testData");
        assertEquals(1, testData.size());
        Map<String, Object> setRow = testData.get(0);
        assertEquals("正常场景", setRow.get("setname"));
        //人员档案 HR 字段已剥离
        String personJson = (String) setRow.get("personjson");
        assertFalse(personJson.contains("orgid") || personJson.contains("postid"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> groupRows = (List<Map<String, Object>>) setRow.get("groups");
        String dataJson = (String) groupRows.get(0).get("dataJson");
        //库 ID 全部翻成业务键
        assertTrue(dataJson.contains("\"g002\""));
        assertTrue(dataJson.contains("\"u001\""));
        assertTrue(dataJson.contains("\"i001\""));
        assertFalse(dataJson.contains(G_EVAL) || dataJson.contains(GI1));
        //预检计数
        assertEquals(1, service.preview(PID).getSummary().getTestDataSets());
    }

    @Test
    void assembleWritesIntegrityFingerprintVerifiableAfterRoundTrip() {
        Map<String, Object> pkg = service.assemble(PID);
        @SuppressWarnings("unchecked")
        Map<String, Object> manifest = (Map<String, Object>) pkg.get(PerfPackageFormat.MANIFEST);
        @SuppressWarnings("unchecked")
        Map<String, Object> integrity = (Map<String, Object>) manifest.get("integrity");
        assertNotNull(integrity);
        assertEquals("SHA-256", integrity.get("algorithm"));
        assertTrue(((String) integrity.get("hash")).matches("[0-9a-f]{64}"));

        //段数量与实际包一致；无 testData 时计数为 0
        @SuppressWarnings("unchecked")
        Map<String, Object> counts = (Map<String, Object>) integrity.get("counts");
        List<Map<String, Object>> groups = (List<Map<String, Object>>) pkg.get(PerfPackageFormat.GROUPS);
        assertEquals(groups.size(), ((Number) counts.get("groups")).intValue());
        assertEquals(0, ((Number) counts.get("testData")).intValue());

        //模拟文件流转：序列化为字节再解析，导入端同规则核验必须通过
        com.alibaba.fastjson2.JSONObject reparsed =
                com.alibaba.fastjson2.JSON.parseObject(com.alibaba.fastjson2.JSON.toJSONString(pkg));
        List<org.farm2.perf.utils.PerfPackageIssue> errors = new java.util.ArrayList<>();
        org.farm2.perf.utils.PerfPackageIntegrity.verify(reparsed, errors);
        assertTrue(errors.isEmpty(), "往返指纹核验应通过:" + errors);
    }

    @Test
    void driftingTestDataIdsWarnInsteadOfBlocking() {
        //票里挂接 ID 已在源项目删除：组行本身正常闭合，DATAJSON 内残留 32 位 ID（用户真机场景）
        String ghostGitem = "99999999999999999999999999999999";
        PerfTdata set = new PerfTdata();
        set.setId("td2-00000000000000000000000000001");
        set.setState("1");
        set.setProjectid(PID);
        set.setSetname("漂移场景");
        set.setSortcode(1);
        set.setIsactive("0");
        set.setPersonjson("{}");
        when(perfTdataDao.findByProject(PID)).thenReturn(List.of(set));
        PerfTdataGroup tg = new PerfTdataGroup();
        tg.setId("tg2-00000000000000000000000000001");
        tg.setState("1");
        tg.setTdataid(set.getId());
        tg.setGroupid(G_EVAL);
        tg.setProjectid(PID);
        tg.setDatajson("{\"tickets\":[{\"objkey\":\"张三\",\"groupId\":\"" + G_EVAL
                + "\",\"unitId\":\"u1\",\"items\":[{\"gitemId\":\"" + ghostGitem + "\",\"rows\":[]}]}]}");
        when(perfTdataGroupDao.findByTdataId(set.getId())).thenReturn(List.of(tg));

        //不阻断：包正常产出且 testData 保留漂移原值
        Map<String, Object> pkg = service.assemble(PID, true);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> testData = (List<Map<String, Object>>) pkg.get("testData");
        @SuppressWarnings("unchecked")
        String dataJson = (String) ((List<Map<String, Object>>) testData.get(0).get("groups")).get(0)
                .get("dataJson");
        assertTrue(dataJson.contains(ghostGitem));

        //警告落 diagnostics
        @SuppressWarnings("unchecked")
        List<String> warnings = (List<String>) ((Map<String, Object>) pkg
                .get(PerfPackageFormat.DIAGNOSTICS)).get("warnings");
        assertTrue(warnings.stream().anyMatch(w -> w.contains("失效的引用")));

        //主体段（剔除 testData）仍然零泄漏，硬闸口径不变
        Map<String, Object> mainOnly = new java.util.LinkedHashMap<>(pkg);
        mainOnly.remove("testData");
        assertFalse(HEX32.matcher(com.alibaba.fastjson2.JSON.toJSONString(mainOnly)).find());
    }
}
