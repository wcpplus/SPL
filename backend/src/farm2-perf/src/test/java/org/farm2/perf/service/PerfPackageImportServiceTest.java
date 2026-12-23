package org.farm2.perf.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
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
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfItype;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.domain.PerfRrule;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.dto.package_dto.PerfPackageImportDto;
import org.farm2.perf.dto.package_dto.PerfPackageImportPreviewDto;
import org.farm2.perf.service.impl.PerfPackageImportService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfPackageImportService 测试：预检阻断/统计与导入写入的业务键反向映射。
 * DAO 用内存账承接 insert，断言落库实体的键闭合与跳过策略。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfPackageImportServiceTest {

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

    private PerfPackageImportService service;

    private final List<PerfIndicator> insertedIndicators = new ArrayList<>();
    private final List<PerfIvalue> insertedValues = new ArrayList<>();
    private final List<PerfGroup> insertedGroups = new ArrayList<>();
    private final List<PerfRaterGroup> insertedRaterGroups = new ArrayList<>();
    private final List<PerfGitem> insertedGitems = new ArrayList<>();
    private final List<PerfEunit> insertedUnits = new ArrayList<>();
    private final List<PerfGroupRefproject> insertedRefs = new ArrayList<>();
    private final List<PerfRrule> insertedRules = new ArrayList<>();
    private final List<PerfTdata> insertedTdata = new ArrayList<>();
    private final List<PerfTdataGroup> insertedTdataGroups = new ArrayList<>();
    private final Map<String, PerfGroup> groupById = new HashMap<>();

    @BeforeEach
    void setUp() {
        service = new PerfPackageImportService(perfProjectDao, perfPtypeDao, perfGroupDao,
                perfRaterGroupDao, perfGitemDao, perfEunitDao, perfGroupRefprojectDao, perfRruleDao,
                perfIndicatorDao, perfIvalueDao, perfItypeDao, perfTargetDao, perfTdataDao, perfTdataGroupDao);
        when(perfProjectDao.findByProkey(any())).thenReturn(null);
        when(perfIndicatorDao.findByIndkey(any())).thenReturn(null);
        when(perfItypeDao.findAllEnabled()).thenReturn(List.of());
        when(perfTargetDao.findAllForMap()).thenReturn(List.of());
        //组插入内存账并模拟 findById（treecode 重建依赖）；FarmUUID.to 模拟 SuperDao 的主键回填
        doAnswer(inv -> {
            PerfGroup g = inv.getArgument(0);
            org.farm2.tools.db.commons.FarmUUID.to(g, "id");
            insertedGroups.add(g);
            groupById.put(g.getId(), g);
            return 1;
        }).when(perfGroupDao).insert(any());
        when(perfGroupDao.findById(any())).thenAnswer(inv -> groupById.get(inv.getArgument(0)));
        doAnswer(inv -> {
            PerfIndicator e = inv.getArgument(0);
            org.farm2.tools.db.commons.FarmUUID.to(e, "id");
            insertedIndicators.add(e);
            return 1;
        }).when(perfIndicatorDao).insert(any());
        doAnswer(inv -> {
            PerfIvalue e = inv.getArgument(0);
            org.farm2.tools.db.commons.FarmUUID.to(e, "id");
            insertedValues.add(e);
            return 1;
        }).when(perfIvalueDao).insert(any());
        doAnswer(inv -> {
            PerfRaterGroup e = inv.getArgument(0);
            org.farm2.tools.db.commons.FarmUUID.to(e, "id");
            insertedRaterGroups.add(e);
            return 1;
        }).when(perfRaterGroupDao).insert(any());
        doAnswer(inv -> {
            PerfGitem e = inv.getArgument(0);
            org.farm2.tools.db.commons.FarmUUID.to(e, "id");
            insertedGitems.add(e);
            return 1;
        }).when(perfGitemDao).insert(any());
        doAnswer(inv -> {
            PerfEunit e = inv.getArgument(0);
            org.farm2.tools.db.commons.FarmUUID.to(e, "id");
            insertedUnits.add(e);
            return 1;
        }).when(perfEunitDao).insert(any());
        doAnswer(inv -> {
            PerfGroupRefproject e = inv.getArgument(0);
            org.farm2.tools.db.commons.FarmUUID.to(e, "id");
            insertedRefs.add(e);
            return 1;
        }).when(perfGroupRefprojectDao).insert(any());
        doAnswer(inv -> {
            PerfRrule e = inv.getArgument(0);
            org.farm2.tools.db.commons.FarmUUID.to(e, "id");
            insertedRules.add(e);
            return 1;
        }).when(perfRruleDao).insert(any());
        doAnswer(inv -> {
            PerfTdata e = inv.getArgument(0);
            org.farm2.tools.db.commons.FarmUUID.to(e, "id");
            insertedTdata.add(e);
            return 1;
        }).when(perfTdataDao).insert(any());
        doAnswer(inv -> {
            PerfTdataGroup e = inv.getArgument(0);
            org.farm2.tools.db.commons.FarmUUID.to(e, "id");
            insertedTdataGroups.add(e);
            return 1;
        }).when(perfTdataGroupDao).insert(any());
        doAnswer(inv -> 1).when(perfGroupDao).update(any());
    }

    /** 标准 v1 纯模板包（含 1/6 型单元、引用行、规则、指标与值槽） */
    private byte[] standardPackage() {
        JSONObject root = new JSONObject();
        JSONObject manifest = new JSONObject();
        manifest.put("formatVersion", 1);
        manifest.put("sourceProkey", "tpl_pro");
        manifest.put("sourceName", "模板项目");
        root.put("manifest", manifest);

        JSONObject project = new JSONObject();
        project.put("prokey", "tpl_pro");
        project.put("name", "模板项目");
        project.put("postscope", null);
        project.put("cycletype", "2");
        project.put("nograde", "1");
        project.put("gradejson", "{\"grades\":[],\"distScope\":1,\"segmentOrgs\":[]}");
        project.put("interviewmode", "0");
        project.put("publishdays", 5);
        root.put("project", project);
        root.put("ptypePath", null);

        JSONObject g1 = new JSONObject();
        g1.put("grpkey", "g001"); g1.put("parentGrpkey", "NONE"); g1.put("name", "总分");
        g1.put("grouptype", "1"); g1.put("childaggr", "weighted_sum"); g1.put("sortcode", 1);
        JSONObject g2 = new JSONObject();
        g2.put("grpkey", "g002"); g2.put("parentGrpkey", "g001"); g2.put("name", "互评组");
        g2.put("grouptype", "2"); g2.put("childaggr", "weighted_sum"); g2.put("sortcode", 1);
        root.put("groups", List.of(g1, g2));

        JSONObject rg = new JSONObject();
        rg.put("name", "互评组360"); rg.put("pickmode", "1"); rg.put("ratercount", 3); rg.put("sortcode", 1);
        root.put("raterGroups", List.of(rg));

        JSONObject gi = new JSONObject();
        gi.put("grpkey", "g002"); gi.put("indkey", "i001"); gi.put("veto", "0");
        gi.put("vetojson", "{\"trigger\":{},\"review\":true}"); gi.put("sortcode", 1);
        root.put("gitems", List.of(gi));

        JSONObject u1 = new JSONObject();
        u1.put("grpkey", "g002"); u1.put("unitkey", "u001"); u1.put("name", "本人");
        u1.put("evaltype", "1"); u1.put("evalref", "NONE"); u1.put("unitaggr", "avg");
        u1.put("itemagg", "weighted_sum"); u1.put("anonymous", "0"); u1.put("failsafe", "1"); u1.put("sortcode", 1);
        JSONObject u2 = new JSONObject();
        u2.put("grpkey", "g002"); u2.put("unitkey", "u002"); u2.put("name", "360互评");
        u2.put("evaltype", "6");
        u2.put("evalref", "{\"raterGroupName\":\"互评组360\",\"name\":\"互评组360\"}");
        u2.put("unitaggr", "avg"); u2.put("itemagg", "weighted_sum");
        u2.put("anonymous", "0"); u2.put("failsafe", "1"); u2.put("sortcode", 2);
        root.put("units", List.of(u1, u2));

        JSONObject ref = new JSONObject();
        ref.put("grpkey", "g002"); ref.put("refProkey", "other_pro");
        ref.put("instaggr", "avg"); ref.put("missingpolicy", "skip"); ref.put("sortcode", 1);
        root.put("refLines", List.of(ref));

        JSONObject rule = new JSONObject();
        rule.put("grade", "A"); rule.put("triggertype", "1"); rule.put("trignum", null);
        rule.put("actiontype", "SYSTEM.NOTIFY"); rule.put("sortcode", 1);
        root.put("rules", List.of(rule));

        JSONObject ind = new JSONObject();
        ind.put("indkey", "i001"); ind.put("name", "服务态度"); ind.put("closure", false);
        ind.put("targetPath", null); ind.put("itypePaths", List.of());
        JSONObject iv = new JSONObject();
        iv.put("valuekey", "v1"); iv.put("name", "得分"); iv.put("valuetype", "3"); iv.put("sortcode", 1);
        ind.put("values", List.of(iv));
        root.put("indicators", List.of(ind));
        root.put("diagnostics", Map.of("warnings", List.of()));
        return JSON.toJSONString(root).getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void previewHappyPathReportsCountsAndCanImport() {
        PerfProject other = new PerfProject();
        other.setProkey("other_pro");
        when(perfProjectDao.findByProkey("other_pro")).thenReturn(other);
        PerfPackageImportPreviewDto preview = service.preview(standardPackage());
        assertTrue(preview.isCanImport());
        assertEquals("tpl_pro", preview.getDefaultProkey());
        assertEquals("模板项目-导入", preview.getDefaultName());
        assertEquals(2, preview.getSummary().getGroups());
        assertEquals(1, preview.getSummary().getRaterGroups());
        assertEquals(1, preview.getSummary().getGitems());
        assertEquals(2, preview.getSummary().getUnits());
        assertEquals(1, preview.getSummary().getIndicatorsNew());
        assertEquals(0, preview.getSummary().getIndicatorsReused());
        assertTrue(preview.getWarnings().isEmpty());
    }

    @Test
    void previewBlocksBadJsonVersionConflictAndBrokenStructure() {
        //坏 JSON
        PerfPackageImportPreviewDto bad = service.preview("{not-json".getBytes(StandardCharsets.UTF_8));
        assertFalse(bad.isCanImport());
        assertHasCode(bad, "PKG_JSON_MALFORMED");
        //版本过高
        JSONObject root = JSON.parseObject(new String(standardPackage(), StandardCharsets.UTF_8));
        root.getJSONObject("manifest").put("formatVersion", 99);
        PerfPackageImportPreviewDto high = service.preview(JSON.toJSONBytes(root));
        assertFalse(high.isCanImport());
        assertTrue(high.getErrors().stream().anyMatch(e -> e.contains("版本")));
        assertHasCode(high, "PKG_VERSION_UNSUPPORTED");
        //PROKEY 冲突
        when(perfProjectDao.findByProkey("tpl_pro")).thenReturn(new PerfProject());
        PerfPackageImportPreviewDto conflict = service.preview(standardPackage());
        assertFalse(conflict.isCanImport());
        assertTrue(conflict.isProkeyConflict());
        assertHasCode(conflict, "PKG_PROKEY_CONFLICT");
        //结构不自洽：父 grpkey 不存在
        JSONObject broken = JSON.parseObject(new String(standardPackage(), StandardCharsets.UTF_8));
        broken.getJSONArray("groups").getJSONObject(1).put("parentGrpkey", "g999");
        PerfPackageImportPreviewDto brokenDto = service.preview(JSON.toJSONBytes(broken));
        assertFalse(brokenDto.isCanImport());
        assertHasCode(brokenDto, "PKG_GRPKEY_DANGLING");
        //非 1/2/6 型单元
        JSONObject badType = JSON.parseObject(new String(standardPackage(), StandardCharsets.UTF_8));
        badType.getJSONArray("units").getJSONObject(0).put("evaltype", "5");
        PerfPackageImportPreviewDto typeDto = service.preview(JSON.toJSONBytes(badType));
        assertFalse(typeDto.isCanImport());
        assertTrue(typeDto.getErrors().stream().anyMatch(e -> e.contains("1/2/6")));
        assertHasCode(typeDto, "PKG_EVALTYPE_UNSUPPORTED");
        //所有预检结果的机器码清单都与中文清单等长同序
        for (PerfPackageImportPreviewDto dto : List.of(bad, high, conflict, brokenDto, typeDto)) {
            assertEquals(dto.getErrors().size(), dto.getErrorCodes().size());
        }
    }

    private static void assertHasCode(PerfPackageImportPreviewDto dto, String code) {
        assertTrue(dto.getErrorCodes().contains(code),
                "应出机器码 " + code + "，实际 " + dto.getErrorCodes());
    }

    @Test
    void previewWarnsDanglingRefAndUnregisteredEvent() {
        //other_pro 不存在→引用跳过警告；把规则事件换成未登记身份→规则跳过警告
        JSONObject root = JSON.parseObject(new String(standardPackage(), StandardCharsets.UTF_8));
        root.getJSONArray("rules").getJSONObject(0).put("actiontype", "FAKE.NOT_EXIST");
        PerfPackageImportPreviewDto preview = service.preview(JSON.toJSONBytes(root));
        assertEquals(1, preview.getSummary().getSkippedRefs());
        assertEquals(1, preview.getSummary().getSkippedRules());
        assertTrue(preview.getWarnings().stream().anyMatch(w -> w.contains("引用项目")));
        assertTrue(preview.getWarnings().stream().anyMatch(w -> w.contains("事件目录")));
    }

    @Test
    void doImportCreatesFullProjectWithBusinessKeyRemapping() {
        PerfProject other = new PerfProject();
        other.setId("other-id");
        other.setProkey("other_pro");
        when(perfProjectDao.findByProkey("other_pro")).thenReturn(other);
        PerfPackageImportDto dto = new PerfPackageImportDto();
        dto.setProkey("new_pro");
        dto.setName("新项目");
        PerfProject project = service.doImport(standardPackage(), dto);

        //项目：草稿+环境字段默认值
        assertEquals("0", project.getPubstate());
        assertNull(project.getPostscope());
        assertEquals("0", project.getInterviewmode());
        assertNull(project.getInterviewkey());
        //指标新建：主行+值槽
        assertEquals(1, insertedIndicators.size());
        assertEquals("i001", insertedIndicators.get(0).getIndkey());
        assertEquals(1, insertedValues.size());
        //组树：两行，子组 treecode 含父+自身 ID
        assertEquals(2, insertedGroups.size());
        PerfGroup child = insertedGroups.stream().filter(g -> "g002".equals(g.getGrpkey())).findFirst().orElseThrow();
        PerfGroup rootGroup = insertedGroups.stream().filter(g -> "g001".equals(g.getGrpkey())).findFirst().orElseThrow();
        assertEquals(rootGroup.getId(), child.getParentid());
        assertTrue(child.getTreecode().startsWith(rootGroup.getTreecode()));
        //360 空壳：无候选范围；SCOPEJSON 为 NOT NULL，以 {} 占位
        assertEquals(1, insertedRaterGroups.size());
        assertEquals("{}", insertedRaterGroups.get(0).getScopejson());
        //挂接：指向新组与新指标
        PerfGitem gitem = insertedGitems.get(0);
        assertEquals(child.getId(), gitem.getGroupid());
        assertEquals(insertedIndicators.get(0).getId(), gitem.getIndid());
        //单元：6 型 evalref 已反向为新组 ID
        PerfEunit u6 = insertedUnits.stream().filter(u -> "u002".equals(u.getUnitkey())).findFirst().orElseThrow();
        JSONObject evalref = JSON.parseObject(u6.getEvalref());
        assertEquals(insertedRaterGroups.get(0).getId(), evalref.getString("raterGroupId"));
        assertEquals(u6.getGroupid(), child.getId());
        //引用行：other_pro 存在→落库且指向其 ID
        assertEquals(1, insertedRefs.size());
        assertEquals("other-id", insertedRefs.get(0).getRefprojectid());
        //规则：SYSTEM.NOTIFY 已登记→落库
        assertEquals(1, insertedRules.size());
        //用户指定的新 PROKEY 生效
        assertEquals("new_pro", project.getProkey());
    }

    @Test
    void doImportReusesExistingIndicatorAndSkipsDangling() {
        //指标已存在→复用不新建
        PerfIndicator existing = new PerfIndicator();
        existing.setId("exist-ind-id");
        existing.setIndkey("i001");
        when(perfIndicatorDao.findByIndkey("i001")).thenReturn(existing);
        PerfPackageImportDto dto = new PerfPackageImportDto();
        dto.setProkey("new_pro2");
        dto.setName("新项目2");
        service.doImport(standardPackage(), dto);

        verify(perfIndicatorDao, never()).insert(any());
        PerfGitem gitem = insertedGitems.get(0);
        assertEquals("exist-ind-id", gitem.getIndid());
        //引用项目不存在→引用行跳过（规则事件 SYSTEM.NOTIFY 合法，照常落库，跳过场景由预检测试覆盖）
        assertTrue(insertedRefs.isEmpty());
    }

    @Test
    void doImportRejectsProkeyConflictAndBadPackage() {
        when(perfProjectDao.findByProkey("dup_pro")).thenReturn(new PerfProject());
        PerfPackageImportDto dto = new PerfPackageImportDto();
        dto.setProkey("dup_pro");
        dto.setName("冲突项目");
        assertThrows(RuntimeException.class, () -> service.doImport(standardPackage(), dto));
        assertThrows(RuntimeException.class, () ->
                service.doImport("broken".getBytes(StandardCharsets.UTF_8), dto));
    }

    @Test
    void previewCountsTestDataSets() {
        byte[] pkg = packageWithTestData();
        PerfPackageImportPreviewDto preview = service.preview(pkg);
        assertTrue(preview.isCanImport());
        assertEquals(1, preview.getSummary().getTestDataSets());
    }

    @Test
    void doImportRestoresTestDataWithBusinessKeyRemappingAndInactive() {
        PerfProject other = new PerfProject();
        other.setId("other-id");
        other.setProkey("other_pro");
        when(perfProjectDao.findByProkey("other_pro")).thenReturn(other);
        PerfPackageImportDto dto = new PerfPackageImportDto();
        dto.setProkey("new_pro3");
        dto.setName("带测试数据项目");
        service.doImport(packageWithTestData(), dto);

        //套：恒未启用，套名/人员档案保留
        assertEquals(1, insertedTdata.size());
        PerfTdata set = insertedTdata.get(0);
        assertEquals("0", set.getIsactive());
        assertEquals("正常场景", set.getSetname());
        assertTrue(set.getPersonjson().contains("张三"));
        assertFalse(set.getPersonjson().contains("orgid"));

        //组行：DATAJSON 业务键全部反向为新库 ID
        assertEquals(1, insertedTdataGroups.size());
        PerfTdataGroup tg = insertedTdataGroups.get(0);
        PerfGroup evalGroup = insertedGroups.stream().filter(g -> "g002".equals(g.getGrpkey())).findFirst().orElseThrow();
        assertEquals(evalGroup.getId(), tg.getGroupid());
        com.alibaba.fastjson2.JSONObject data = com.alibaba.fastjson2.JSON.parseObject(tg.getDatajson());
        com.alibaba.fastjson2.JSONObject ticket = data.getJSONArray("tickets").getJSONObject(0);
        assertEquals(evalGroup.getId(), ticket.getString("groupId"));
        PerfEunit u1 = insertedUnits.stream().filter(u -> "u001".equals(u.getUnitkey())).findFirst().orElseThrow();
        assertEquals(u1.getId(), ticket.getString("unitId"));
        PerfGitem gitem = insertedGitems.get(0);
        assertEquals(gitem.getId(), ticket.getJSONArray("items").getJSONObject(0).getString("gitemId"));
        //业务键不得残留在票内
        assertFalse(tg.getDatajson().contains("\"g002\"") || tg.getDatajson().contains("\"u001\"")
                || tg.getDatajson().contains("\"i001\""));
    }

    /** 在标准包上挂一套业务键形态的测试数据 */
    private byte[] packageWithTestData() {
        com.alibaba.fastjson2.JSONObject root =
                com.alibaba.fastjson2.JSON.parseObject(new String(standardPackage(), StandardCharsets.UTF_8));
        com.alibaba.fastjson2.JSONObject set = new com.alibaba.fastjson2.JSONObject();
        set.put("setname", "正常场景");
        set.put("sortcode", 1);
        set.put("personjson", "{\"persons\":[{\"objkey\":\"张三\",\"coef\":1}]}");
        set.put("paramvals", null);
        com.alibaba.fastjson2.JSONObject groupRow = new com.alibaba.fastjson2.JSONObject();
        groupRow.put("grpkey", "g002");
        groupRow.put("dataJson", "{\"skippedUnitIds\":[\"u001\"],"
                + "\"tickets\":[{\"objkey\":\"张三\",\"groupId\":\"g002\",\"unitId\":\"u001\","
                + "\"raterKey\":null,\"items\":[{\"gitemId\":\"i001\",\"rows\":[]}]}]}");
        set.put("groups", List.of(groupRow));
        root.put("testData", List.of(set));
        return com.alibaba.fastjson2.JSON.toJSONBytes(root);
    }

    @Test
    void driftingTestDataIdsPassWithWarning() {
        //testData 段内 32 位漂移 ID：分段闸放行（试算偏差告警承接），预检给警告不阻断
        com.alibaba.fastjson2.JSONObject root =
                com.alibaba.fastjson2.JSON.parseObject(new String(packageWithTestData(), StandardCharsets.UTF_8));
        com.alibaba.fastjson2.JSONObject set = root.getJSONArray("testData").getJSONObject(0);
        com.alibaba.fastjson2.JSONObject row = set.getJSONArray("groups").getJSONObject(0);
        row.put("dataJson", "{\"tickets\":[{\"groupId\":\"g002\",\"unitId\":\"u001\","
                + "\"items\":[{\"gitemId\":\"99999999999999999999999999999999\",\"rows\":[]}]}]}");

        PerfPackageImportPreviewDto dto =
                service.preview(com.alibaba.fastjson2.JSON.toJSONBytes(root));
        assertTrue(dto.isCanImport());
        assertEquals(1, dto.getSummary().getTestDataSets());
        assertTrue(dto.getWarnings().stream().anyMatch(w -> w.contains("失效")));
    }

    @Test
    void signedPackageWithTestDataPassesFullPreview() {
        //回归：带 testData 的签名好包走完整 parseRoot（分段泄漏闸）+指纹核验必须可导入。
        //曾因 parseRoot 内 remove+put testData 改变 JSONObject 键序，导致 canonical 哈希必然不符。
        JSONObject root = JSON.parseObject(new String(packageWithTestData(), StandardCharsets.UTF_8));
        org.farm2.perf.utils.PerfPackageIntegrity.sign(root);
        PerfPackageImportPreviewDto dto = service.preview(JSON.toJSONBytes(root));
        assertTrue(dto.isCanImport(), "带测试数据的签名包不应有阻断错误:" + dto.getErrors());
        assertEquals(1, dto.getSummary().getTestDataSets());
    }

    @Test
    void integrityFingerprintBlocksTamperedPackage() {
        //标准包先签名（JSONObject 即 Map），好包预检可导入
        JSONObject root = JSON.parseObject(new String(standardPackage(), StandardCharsets.UTF_8));
        org.farm2.perf.utils.PerfPackageIntegrity.sign(root);
        PerfPackageImportPreviewDto ok = service.preview(JSON.toJSONBytes(root));
        assertTrue(ok.isCanImport());

        //篡改一个分组名：预检指纹拦截
        root.getJSONArray("groups").getJSONObject(0).put("name", "被篡改的分组");
        PerfPackageImportPreviewDto bad = service.preview(JSON.toJSONBytes(root));
        assertFalse(bad.isCanImport());
        assertTrue(bad.getErrors().stream().anyMatch(e -> e.contains("完整性校验失败")));
        assertHasCode(bad, "PKG_INTEGRITY_FINGERPRINT");

        //正式导入同样硬拦，防绕过
        PerfPackageImportDto dto = new PerfPackageImportDto();
        dto.setProkey("integ_pro");
        dto.setName("完整性测试");
        assertThrows(RuntimeException.class,
                () -> service.doImport(JSON.toJSONBytes(root), dto));
    }

    @Test
    void mainBodyLeakStillBlocked() {
        //主体段（非 testData）出现 32 位库 ID：零容忍硬拒，分段改造不放松主体闸
        com.alibaba.fastjson2.JSONObject root =
                com.alibaba.fastjson2.JSON.parseObject(new String(standardPackage(), StandardCharsets.UTF_8));
        root.getJSONObject("project").put("name", "项目 99999999999999999999999999999999");

        PerfPackageImportPreviewDto dto =
                service.preview(com.alibaba.fastjson2.JSON.toJSONBytes(root));
        assertFalse(dto.isCanImport());
        assertTrue(dto.getErrors().stream().anyMatch(e -> e.contains("未翻译的库内 ID")));
        assertHasCode(dto, "PKG_RAW_ID_LEAK");
    }
}
