package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.dao.PerfRruleDao;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.domain.PerfRrule;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * CONFJSON v2 装配器（P4-F1-4，详设 §四/§5.4 S1）：
 * 八段齐全、360 组/窗口入快照、索引 Map 不泄漏、SNAPJSON 同形。
 */
@ExtendWith(MockitoExtension.class)
class PerfConfJsonAssemblerTest {

    @Mock
    private SchemeSnapshotLoader loader;
    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfRaterGroupDao perfRaterGroupDao;
    @Mock
    private PerfRruleDao perfRruleDao;
    @Mock
    private LocalOrgDao localOrgDao;

    private PerfConfJsonAssembler assembler;

    @BeforeEach
    void setUp() {
        assembler = new PerfConfJsonAssembler(loader, perfProjectDao, perfRaterGroupDao,
                perfRruleDao, localOrgDao);

        Scheme.Unit u = new Scheme.Unit();
        u.setId("u1");
        u.setEvaltype("6");
        u.setEvalref("{\"raterGroupId\":\"rg1\"}");
        u.setMinrater(3);
        Scheme.Gitem g = new Scheme.Gitem();
        g.setId("gi1");
        g.setGroupId("grp1");
        g.setIndkey("output");
        Scheme scheme = new Scheme();
        scheme.setProjectId("p1");
        scheme.setProkey("demo");
        scheme.setUnits(List.of(u));
        scheme.setGitems(List.of(g));
        scheme.setGroups(List.of());
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        when(loader.loadCycleScheme("p1")).thenReturn(scheme);

        PerfProject project = new PerfProject();
        project.setId("p1");
        project.setProkey("demo");
        project.setName("演示考核");
        project.setNograde("0");
        project.setPublishdays(5);
        project.setAppealdays(7);
        when(perfProjectDao.findById("p1")).thenReturn(project);

        PerfRaterGroup rg = new PerfRaterGroup();
        rg.setId("rg1");
        rg.setName("同事互评组");
        rg.setScopejson("{\"posts\":[]}");
        rg.setPickmode("1");
        rg.setRatercount(5);
        rg.setMinrater(3);
        when(perfRaterGroupDao.findByProject("p1")).thenReturn(List.of(rg));
    }

    @Test
    void build_hasEightSectionsAndRuntimeContent() {
        ConfSnapshot.Window w1 = new ConfSnapshot.Window();
        //F2c-2：窗口挂评价人单元（unitId 主维度，groupId 冗余）
        w1.setUnitId("u1");
        w1.setGroupId("grp1");
        w1.setWinBegin("20261125000000");
        w1.setWinEnd("20261210235959");

        ConfSnapshot snapshot = assembler.build("p1", List.of(w1));
        assertEquals(4, snapshot.getVersion());
        assertNotNull(snapshot.getFrozenAt());
        assertEquals("演示考核", snapshot.getProject().getName());
        assertEquals("demo", snapshot.getProject().getProkey());
        assertEquals(Integer.valueOf(5), snapshot.getProject().getPublishDays());
        assertEquals(Integer.valueOf(7), snapshot.getProject().getAppealDays());
        //F1b：mock 项目未设两开关（null）→ needConfirm=false、needMgrConfirm 防御性按双签兜底 true
        assertFalse(snapshot.getProject().getNeedConfirm());
        assertTrue(snapshot.getProject().getNeedMgrConfirm());
        assertEquals(1, snapshot.getUnits().size());
        assertEquals("6", snapshot.getUnits().get(0).getEvaltype());

        assertEquals(1, snapshot.getRaterGroups().size());
        ConfSnapshot.RaterGroup rg = snapshot.getRaterGroups().get(0);
        assertEquals("rg1", rg.getId());
        assertEquals(Integer.valueOf(5), rg.getRaterCount());
        assertEquals(Integer.valueOf(3), rg.getMinVotes());

        assertEquals(1, snapshot.getWindows().size());
        assertEquals("u1", snapshot.getWindows().get(0).getUnitId());
        assertEquals("20261125000000", snapshot.getWindows().get(0).getWinBegin());
    }

    @Test
    void json_hasNoIndexMapsAndNullWindowsBecomesEmpty() {
        ConfSnapshot snapshot = assembler.build("p1", null);
        String json = assembler.toJson(snapshot);
        JSONObject obj = JSON.parseObject(json);
        assertEquals(4, obj.getIntValue("version"));
        assertTrue(obj.containsKey("raterGroups"));
        assertTrue(obj.containsKey("windows"));
        //Scheme 顶层便捷索引 Map 不得进快照
        assertFalse(json.contains("groupById"));
        assertFalse(json.contains("unitsByGroup"));
        //运行期 skipped 不进快照（周期装配恒 false，@JSONField 屏蔽）
        assertFalse(json.contains("skipped"));
        //showRowLock 是持久化配置，保留
        assertTrue(json.contains("showRowLock"));
        //6 型运行期字段在 units JSON 内
        assertTrue(json.contains("\"evaltype\":\"6\""));
        assertTrue(json.contains("\"evalref\""));
    }

    @Test
    void build_freezeConfirmFlagsFromProject() {
        //F1b：开确认+仅本人模式，两 Boolean 随快照冻结
        PerfProject selfOnly = new PerfProject();
        selfOnly.setId("p1");
        selfOnly.setProkey("demo");
        selfOnly.setName("演示考核");
        selfOnly.setNograde("0");
        selfOnly.setNeedconfirm("1");
        selfOnly.setNeedmgrconfirm("0");
        when(perfProjectDao.findById("p1")).thenReturn(selfOnly);

        ConfSnapshot snapshot = assembler.build("p1", List.of());

        assertTrue(snapshot.getProject().getNeedConfirm());
        assertFalse(snapshot.getProject().getNeedMgrConfirm());
    }

    @Test
    void build_freezesResultRules() {
        PerfRrule rule = new PerfRrule();
        rule.setId("rr1");
        rule.setGrade("A");
        rule.setTriggertype("2");
        rule.setTrignum(3);
        rule.setActiontype("PERF.RESULT");
        rule.setParasjson("{\"reason\":\"连续优秀\"}");
        rule.setSortcode(2);
        when(perfRruleDao.findByProject("p1")).thenReturn(List.of(rule));

        ConfSnapshot snapshot = assembler.build("p1", List.of());

        assertEquals(1, snapshot.getRrules().size());
        assertEquals("rr1", snapshot.getRrules().get(0).getId());
        assertEquals("2", snapshot.getRrules().get(0).getTriggerType());
        assertEquals(Integer.valueOf(3), snapshot.getRrules().get(0).getTrigNum());
        assertEquals("PERF.RESULT", snapshot.getRrules().get(0).getActionType());
        assertTrue(snapshot.getRrules().get(0).getParasJson().contains("连续优秀"));
    }

    @Test
    void build_freezesAuthoritativeSegmentOrgMembers() {
        PerfProject project = perfProjectDao.findById("p1");
        project.setGradejson("{\"distScope\":\"2\",\"grades\":[],\"gradeTree\":[],"
                + "\"segmentOrgs\":[{\"id\":\"o1\",\"name\":\"旧名称\",\"treecode\":\"old\"}]}");
        LocalOrg root = new LocalOrg();
        root.setId("o1");
        root.setName("总部");
        root.setState("1");
        root.setTreecode("001");
        LocalOrg child = new LocalOrg();
        child.setId("o2");
        child.setName("分部");
        child.setState("1");
        child.setTreecode("001002");
        when(localOrgDao.findById("o1")).thenReturn(root);
        when(localOrgDao.findSubNodes("o1")).thenReturn(List.of(root, child));

        ConfSnapshot snapshot = assembler.build("p1", List.of());
        var envelope = GradeTreeParser.parse(snapshot.getProject().getGradeJson());

        assertEquals("总部", envelope.getSegmentOrgs().get(0).getName());
        assertEquals("001", envelope.getSegmentOrgs().get(0).getTreecode());
        assertEquals(new java.util.LinkedHashSet<>(List.of("o1", "o2")),
                envelope.getSegmentOrgs().get(0).getMemberOrgIds());
    }

    @Test
    void gitemSnapshots_sameShapeKeyedById() {
        ConfSnapshot snapshot = assembler.build("p1", List.of());
        LinkedHashMap<String, String> snaps = assembler.gitemSnapshots(snapshot);
        assertEquals(1, snaps.size());
        assertTrue(snaps.containsKey("gi1"));
        Map<String, Object> g = JSON.parseObject(snaps.get("gi1"));
        assertEquals("output", g.get("indkey"));
    }
}
