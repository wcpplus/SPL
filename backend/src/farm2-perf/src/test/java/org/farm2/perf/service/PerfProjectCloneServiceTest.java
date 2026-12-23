package org.farm2.perf.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfPtypeDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.dao.PerfRruleDao;
import org.farm2.perf.dao.PerfTdataDao;
import org.farm2.perf.dao.PerfTdataGroupDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.domain.PerfRrule;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.dto.PerfProjectCopyDto;
import org.farm2.perf.service.impl.PerfProjectCloneService;
import org.farm2.tools.db.commons.FarmUUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfProjectCloneService 单测（Mockito，无需 DB）：
 * 九表克隆完整性、四本 ID 映射账重接、JSON 内 ID 重写、PROKEY 撞码/源缺失/分类失效拦截、
 * 试算样本可选克隆与漂移残票保留。dao.insert 统一用 FarmUUID.to 回填主键并落内存账，
 * 模拟 SuperDao.insert 的真实行为。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfProjectCloneServiceTest {

    @Mock private PerfProjectDao perfProjectDao;
    @Mock private PerfPtypeDao perfPtypeDao;
    @Mock private PerfGroupDao perfGroupDao;
    @Mock private PerfRaterGroupDao perfRaterGroupDao;
    @Mock private PerfGitemDao perfGitemDao;
    @Mock private PerfEunitDao perfEunitDao;
    @Mock private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Mock private PerfRruleDao perfRruleDao;
    @Mock private PerfTdataDao perfTdataDao;
    @Mock private PerfTdataGroupDao perfTdataGroupDao;

    @InjectMocks
    private PerfProjectCloneService service;

    /** stubFullSource 构造的源项目实体（部分用例需改其分类后重测） */
    private PerfProject sourceProject;

    /** 各表新实体内存账：insert 落账，findById 从账取（树码重建依赖） */
    private final Map<String, PerfGroup> groupStore = new HashMap<>();
    private final Map<String, PerfRaterGroup> raterGroupStore = new HashMap<>();
    private final Map<String, PerfGitem> gitemStore = new HashMap<>();
    private final Map<String, PerfEunit> unitStore = new HashMap<>();
    private final Map<String, PerfTdata> tdataStore = new HashMap<>();
    private final Map<String, PerfTdataGroup> tdataGroupStore = new HashMap<>();

    @BeforeEach
    void stubInserts() {
        doAnswer(inv -> {
            FarmUUID.to(inv.getArgument(0), "id");
            return null;
        }).when(perfProjectDao).insert(any());
        doAnswer(inv -> {
            PerfGroup g = inv.getArgument(0);
            FarmUUID.to(g, "id");
            groupStore.put(g.getId(), g);
            return null;
        }).when(perfGroupDao).insert(any());
        when(perfGroupDao.findById(any())).thenAnswer(inv -> groupStore.get(inv.getArgument(0)));
        doAnswer(inv -> {
            PerfRaterGroup rg = inv.getArgument(0);
            FarmUUID.to(rg, "id");
            raterGroupStore.put(rg.getId(), rg);
            return null;
        }).when(perfRaterGroupDao).insert(any());
        doAnswer(inv -> {
            PerfGitem gi = inv.getArgument(0);
            FarmUUID.to(gi, "id");
            gitemStore.put(gi.getId(), gi);
            return null;
        }).when(perfGitemDao).insert(any());
        doAnswer(inv -> {
            PerfEunit u = inv.getArgument(0);
            FarmUUID.to(u, "id");
            unitStore.put(u.getId(), u);
            return null;
        }).when(perfEunitDao).insert(any());
        doAnswer(inv -> {
            FarmUUID.to(inv.getArgument(0), "id");
            return null;
        }).when(perfGroupRefprojectDao).insert(any());
        doAnswer(inv -> {
            FarmUUID.to(inv.getArgument(0), "id");
            return null;
        }).when(perfRruleDao).insert(any());
        doAnswer(inv -> {
            PerfTdata t = inv.getArgument(0);
            FarmUUID.to(t, "id");
            tdataStore.put(t.getId(), t);
            return null;
        }).when(perfTdataDao).insert(any());
        doAnswer(inv -> {
            PerfTdataGroup tg = inv.getArgument(0);
            FarmUUID.to(tg, "id");
            tdataGroupStore.put(tg.getId(), tg);
            return null;
        }).when(perfTdataGroupDao).insert(any());
    }

    /** 源项目+根组+聚合组+评价组+引用组的完整结构（含 6/7 型单元、挂接、引用行、规则） */
    private void stubFullSource() {
        PerfProject src = new PerfProject();
        sourceProject = src;
        src.setId("src-proj");
        src.setState("1");
        src.setProkey("src_pro");
        src.setName("源项目");
        src.setCategoryid("NONE");
        src.setCycletype("2");
        src.setCycleanchor(null);
        src.setNograde("0");
        src.setNeedconfirm("1");
        src.setNeedmgrconfirm("1");
        src.setConfirmdays(7);
        src.setGradejson("{\"grades\":[]}");
        src.setPublishdays(5);
        src.setAppealdays(3);
        src.setInterviewmode("2");
        src.setInterviewkey("zhangsan");
        src.setInterviewname("张三");
        src.setWarnjson("{\"windowRemindDays\":2}");
        src.setPubstate("1");
        src.setNote("源项目内部备注");
        when(perfProjectDao.findById("src-proj")).thenReturn(src);
        when(perfProjectDao.findByProkey("new_pro")).thenReturn(null);

        PerfGroup root = group("g1", "NONE", "g1", "g001", "总分", "1");
        PerfGroup agg = group("g2", "g1", "g1g2", "g002", "业绩组", "1");
        PerfGroup evalG = group("g3", "g2", "g1g2g3", "g003", "领导评组", "2");
        PerfGroup refG = group("g4", "g2", "g1g2g4", "g004", "外部引用组", "3");
        when(perfGroupDao.findAllByProject("src-proj")).thenReturn(List.of(root, agg, evalG, refG));

        PerfRaterGroup rg = new PerfRaterGroup();
        rg.setId("rg1");
        rg.setState("1");
        rg.setProjectid("src-proj");
        rg.setName("360 互评组");
        rg.setScopejson("{\"users\":[\"lisi\"]}");
        rg.setPickmode("1");
        rg.setRatercount(3);
        rg.setMinrater(2);
        rg.setSortcode(1);
        when(perfRaterGroupDao.findByProject("src-proj")).thenReturn(List.of(rg));

        PerfGitem gi = new PerfGitem();
        gi.setId("gi1");
        gi.setState("1");
        gi.setProjectid("src-proj");
        gi.setGroupid("g3");
        gi.setIndid("ind-1");
        gi.setWeight(new java.math.BigDecimal("100"));
        gi.setDynamicadd("0");
        gi.setTargetjson("{\"v1\":{\"base\":60}}");
        gi.setMapjson("{\"v1\":{\"opt1\":{\"score\":10}}}");
        gi.setVeto("0");
        gi.setScoreformula(null);
        gi.setSnapjson(null);
        gi.setSortcode(1);
        gi.setNote("挂接内部备注");
        when(perfGitemDao.findAllByProject("src-proj")).thenReturn(List.of(gi));

        PerfEunit u6 = new PerfEunit();
        u6.setId("u1");
        u6.setState("1");
        u6.setProjectid("src-proj");
        u6.setGroupid("g3");
        u6.setUnitkey("u001");
        u6.setName("360 互评");
        u6.setEvaltype("6");
        u6.setEvalref("{\"raterGroupId\":\"rg1\",\"name\":\"360 互评组\"}");
        u6.setFailsafe("1");
        u6.setShowunits(null);
        u6.setUnitaggr("avg");
        u6.setItemagg("weighted_sum");
        u6.setAnonymous("0");
        u6.setRatablejson("{\"gi1\":{\"values\":[\"v1\"]}}");
        u6.setShowvaluejson(null);
        u6.setShowrowlock("0");
        u6.setWindjson("{\"start\":\"D-5\",\"end\":\"D+10\"}");
        u6.setSortcode(1);

        PerfEunit u7 = new PerfEunit();
        u7.setId("u2");
        u7.setState("1");
        u7.setProjectid("src-proj");
        u7.setGroupid("g3");
        u7.setUnitkey("u002");
        u7.setName("系统取数");
        u7.setEvaltype("7");
        u7.setEvalref("{\"name\":\"数据提取\",\"items\":{\"gi1\":{\"values\":{\"v1\":{\"aggr\":\"avg\",\"missing\":\"skip\",\"defval\":null}}}}}");
        u7.setFailsafe("1");
        u7.setUnitaggr("avg");
        u7.setItemagg("weighted_sum");
        u7.setAnonymous("0");
        u7.setRatablejson(null);
        u7.setShowvaluejson(null);
        u7.setShowrowlock("0");
        u7.setSortcode(2);
        when(perfEunitDao.findAllByProject("src-proj")).thenReturn(List.of(u6, u7));

        PerfGroupRefproject ref = new PerfGroupRefproject();
        ref.setId("ref1");
        ref.setState("1");
        ref.setProjectid("src-proj");
        ref.setGroupid("g4");
        ref.setRefprojectid("other-proj");
        ref.setInstaggr("avg");
        ref.setMissingpolicy("skip");
        ref.setWeight(new java.math.BigDecimal("30"));
        ref.setSortcode(1);
        when(perfGroupRefprojectDao.findAllByProject("src-proj")).thenReturn(List.of(ref));

        PerfRrule rule = new PerfRrule();
        rule.setId("rr1");
        rule.setState("1");
        rule.setProjectid("src-proj");
        rule.setGrade("A");
        rule.setTriggertype("1");
        rule.setTrignum(null);
        rule.setActiontype("SYSTEM.NOTIFY");
        rule.setParasjson(null);
        rule.setSortcode(1);
        when(perfRruleDao.findByProject("src-proj")).thenReturn(List.of(rule));

        when(perfTdataDao.findByProject("src-proj")).thenReturn(List.of());
        when(perfTdataGroupDao.findByTdataId(any())).thenReturn(List.of());
    }

    private PerfGroup group(String id, String parentId, String treecode, String grpkey,
                            String name, String grouptype) {
        PerfGroup g = new PerfGroup();
        g.setId(id);
        g.setState("1");
        g.setProjectid("src-proj");
        g.setParentid(parentId);
        g.setTreecode(treecode);
        g.setSortcode(1);
        g.setGrpkey(grpkey);
        g.setName(name);
        g.setGrouptype(grouptype);
        g.setInitscore(java.math.BigDecimal.ZERO);
        g.setChildaggr("weighted_sum");
        return g;
    }

    private PerfProjectCopyDto dto() {
        PerfProjectCopyDto dto = new PerfProjectCopyDto();
        dto.setName(" 新项目 ");
        dto.setProkey("new_pro");
        dto.setCategoryid(null);//跟随源分类 NONE
        dto.setCopyTdata(false);
        return dto;
    }

    @Test
    void cloneFullDefinitionWithIdRemappingAndDraftState() {
        stubFullSource();
        PerfProject target = service.clone("src-proj", dto());

        //项目主表：身份换新、配置原样、草稿态、备注清空
        assertEquals("new_pro", target.getProkey());
        assertEquals("新项目", target.getName());
        assertEquals("0", target.getPubstate(), "副本恒草稿");
        assertEquals("1", target.getState());
        assertNull(target.getNote(), "项目备注不复制");
        assertEquals("2", target.getCycletype());
        assertEquals("0", target.getNograde());
        assertEquals(7, target.getConfirmdays());
        assertEquals(3, target.getAppealdays());
        assertEquals("zhangsan", target.getInterviewkey());
        assertEquals("{\"windowRemindDays\":2}", target.getWarnjson());

        //四组全部克隆，短码原样、树码按新 ID 重建
        assertEquals(4, groupStore.size());
        PerfGroup newRoot = groupStore.values().stream().filter(g -> "g001".equals(g.getGrpkey())).findFirst().orElseThrow();
        PerfGroup newEval = groupStore.values().stream().filter(g -> "g003".equals(g.getGrpkey())).findFirst().orElseThrow();
        assertEquals("NONE", newRoot.getParentid());
        assertEquals(newRoot.getId(), newRoot.getTreecode(), "根树码=自身 ID");
        assertTrue(newEval.getTreecode().startsWith(newRoot.getId()), "子组树码以根新 ID 起头");
        assertTrue(newEval.getTreecode().endsWith(newEval.getId()), "叶组树码以自身新 ID 收尾");
        assertEquals(target.getId(), newEval.getProjectid());
        assertEquals("领导评组", newEval.getName());

        //评价人组克隆，6 型单元 EVALREF 指向新评价人组 ID
        assertEquals(1, raterGroupStore.size());
        PerfRaterGroup newRg = raterGroupStore.values().iterator().next();
        assertEquals(target.getId(), newRg.getProjectid());
        assertEquals("360 互评组", newRg.getName());
        PerfEunit newU6 = unitStore.values().stream().filter(u -> "u001".equals(u.getUnitkey())).findFirst().orElseThrow();
        JSONObject ref6 = JSON.parseObject(newU6.getEvalref());
        assertEquals(newRg.getId(), ref6.getString("raterGroupId"));
        assertEquals("360 互评组", ref6.getString("name"));

        //7 型单元 items 挂接键重写
        PerfEunit newU7 = unitStore.values().stream().filter(u -> "u002".equals(u.getUnitkey())).findFirst().orElseThrow();
        JSONObject ref7 = JSON.parseObject(newU7.getEvalref());
        PerfGitem newGi = gitemStore.values().iterator().next();
        assertTrue(ref7.getJSONObject("items").containsKey(newGi.getId()));
        assertFalse(ref7.getJSONObject("items").containsKey("gi1"));

        //挂接：指标 ID 原样、备注/快照清空、RATABLEJSON 键重写
        assertEquals("ind-1", newGi.getIndid());
        assertNull(newGi.getNote());
        assertNull(newGi.getSnapjson());
        JSONObject ratable = JSON.parseObject(newU6.getRatablejson());
        assertTrue(ratable.containsKey(newGi.getId()));
        assertFalse(ratable.containsKey("gi1"));

        //引用行：被引外部项目 ID 原样，本组接新引用组 ID
        PerfGroup newRefGroup = groupStore.values().stream()
                .filter(g -> "g004".equals(g.getGrpkey())).findFirst().orElseThrow();
        ArgumentCaptor<PerfGroupRefproject> refCap = ArgumentCaptor.forClass(PerfGroupRefproject.class);
        verify(perfGroupRefprojectDao).insert(refCap.capture());
        assertEquals("other-proj", refCap.getValue().getRefprojectid());
        assertEquals(newRefGroup.getId(), refCap.getValue().getGroupid());
        assertEquals("avg", refCap.getValue().getInstaggr());

        //规则原样克隆到新项目
        ArgumentCaptor<PerfRrule> ruleCap = ArgumentCaptor.forClass(PerfRrule.class);
        verify(perfRruleDao).insert(ruleCap.capture());
        assertEquals(target.getId(), ruleCap.getValue().getProjectid());
        assertEquals("SYSTEM.NOTIFY", ruleCap.getValue().getActiontype());

        //默认不带试算样本
        verify(perfTdataDao, never()).insert(any());
        verify(perfTdataGroupDao, never()).insert(any());
    }

    @Test
    void cloneWithTdataRewritesEmbeddedIdsAndDeactivatesSets() {
        stubFullSource();
        PerfTdata set = new PerfTdata();
        set.setId("t1");
        set.setState("1");
        set.setProjectid("src-proj");
        set.setSetname("正常场景");
        set.setSortcode(1);
        set.setIsactive("1");
        set.setPersonjson("{\"persons\":[]}");
        set.setParamvals("{\"param_x\":1}");
        when(perfTdataDao.findByProject("src-proj")).thenReturn(List.of(set));

        PerfTdataGroup row = new PerfTdataGroup();
        row.setId("tg1");
        row.setState("1");
        row.setTdataid("t1");
        row.setGroupid("g3");
        row.setProjectid("src-proj");
        row.setDatajson("{\"skippedUnitIds\":[\"u1\"],"
                + "\"tickets\":[{\"objkey\":\"p1\",\"groupId\":\"g3\",\"unitId\":\"u1\",\"raterKey\":null,"
                + "\"items\":[{\"gitemId\":\"gi1\",\"rows\":[]}]},"
                + "{\"objkey\":\"p2\",\"groupId\":\"g3\",\"unitId\":\"ghost\",\"items\":[]},"
                + "{\"objkey\":\"p3\",\"groupId\":\"g3\",\"unitId\":\"NONE\",\"items\":[]}]}");
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of(row));

        PerfProjectCopyDto dto = dto();
        dto.setCopyTdata(true);
        service.clone("src-proj", dto);

        assertEquals(1, tdataStore.size());
        PerfTdata newSet = tdataStore.values().iterator().next();
        assertEquals("0", newSet.getIsactive(), "副本样本统一未启用");
        assertEquals("正常场景", newSet.getSetname());
        assertEquals("{\"persons\":[]}", newSet.getPersonjson());

        PerfTdataGroup newRow = tdataGroupStore.values().iterator().next();
        JSONObject json = JSON.parseObject(newRow.getDatajson());
        PerfGroup newEval = groupStore.values().stream().filter(g -> "g003".equals(g.getGrpkey())).findFirst().orElseThrow();
        PerfEunit newU1 = unitStore.values().stream().filter(u -> "u001".equals(u.getUnitkey())).findFirst().orElseThrow();
        PerfGitem newGi = gitemStore.values().iterator().next();

        assertEquals(List.of(newU1.getId()), json.getJSONArray("skippedUnitIds").toJavaList(String.class));
        JSONObject t1 = json.getJSONArray("tickets").getJSONObject(0);
        assertEquals(newEval.getId(), t1.getString("groupId"));
        assertEquals(newU1.getId(), t1.getString("unitId"));
        assertEquals(newGi.getId(), t1.getJSONArray("items").getJSONObject(0).getString("gitemId"));
        //漂移残票：映射缺失保留原 ID；共评占位 NONE 不动
        JSONObject t2 = json.getJSONArray("tickets").getJSONObject(1);
        assertEquals("ghost", t2.getString("unitId"));
        JSONObject t3 = json.getJSONArray("tickets").getJSONObject(2);
        assertEquals("NONE", t3.getString("unitId"));
    }

    @Test
    void cloneSharedGroupTicketsWithoutDanglingGitemIds() {
        stubFullSource();
        //追加共评组 g5（GROUPTYPE=4）与其挂接 gi2（覆盖 stubFullSource 的组/挂接清单存根）
        PerfGroup sharedG = group("g5", "g2", "g1g2g5", "g005", "服务态度共评组", "4");
        when(perfGroupDao.findAllByProject("src-proj")).thenAnswer(inv -> {
            List<PerfGroup> base = new java.util.ArrayList<>();
            base.add(group("g1", "NONE", "g1", "g001", "总分", "1"));
            base.add(group("g2", "g1", "g1g2", "g002", "业绩组", "1"));
            base.add(group("g3", "g2", "g1g2g3", "g003", "领导评组", "2"));
            base.add(group("g4", "g2", "g1g2g4", "g004", "外部引用组", "3"));
            base.add(sharedG);
            return base;
        });
        PerfGitem gi2 = new PerfGitem();
        gi2.setId("gi2");
        gi2.setState("1");
        gi2.setProjectid("src-proj");
        gi2.setGroupid("g5");
        gi2.setIndid("ind-2");
        gi2.setDynamicadd("0");
        gi2.setSnapjson(null);
        gi2.setSortcode(1);
        when(perfGitemDao.findAllByProject("src-proj")).thenAnswer(inv -> {
            List<PerfGitem> all = new java.util.ArrayList<>();
            PerfGitem gi1 = new PerfGitem();
            gi1.setId("gi1");
            gi1.setState("1");
            gi1.setProjectid("src-proj");
            gi1.setGroupid("g3");
            gi1.setIndid("ind-1");
            gi1.setDynamicadd("0");
            gi1.setSortcode(1);
            all.add(gi1);
            all.add(gi2);
            return all;
        });

        PerfTdata set = new PerfTdata();
        set.setId("t1");
        set.setState("1");
        set.setProjectid("src-proj");
        set.setSetname("共评场景");
        set.setSortcode(1);
        set.setIsactive("1");
        when(perfTdataDao.findByProject("src-proj")).thenReturn(List.of(set));

        PerfTdataGroup sharedRow = new PerfTdataGroup();
        sharedRow.setId("tg5");
        sharedRow.setState("1");
        sharedRow.setTdataid("t1");
        sharedRow.setGroupid("g5");
        sharedRow.setProjectid("src-proj");
        sharedRow.setDatajson("{\"sharedTickets\":[{\"objkey\":\"sysadmin\",\"groupId\":\"g5\","
                + "\"unitId\":\"NONE\",\"raterKey\":\"SHARED\","
                + "\"items\":[{\"gitemId\":\"gi2\",\"indkey\":\"i002\","
                + "\"rows\":[{\"dynId\":\"NONE\",\"values\":{\"v1\":88}}]}]}]}");
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of(sharedRow));

        PerfProjectCopyDto dto = dto();
        dto.setCopyTdata(true);
        service.clone("src-proj", dto);

        PerfGroup newShared = groupStore.values().stream()
                .filter(g -> "g005".equals(g.getGrpkey())).findFirst().orElseThrow();
        PerfGitem newGi2 = gitemStore.values().stream()
                .filter(g -> "ind-2".equals(g.getIndid())).findFirst().orElseThrow();
        PerfTdataGroup newRow = tdataGroupStore.values().iterator().next();
        JSONObject out = JSON.parseObject(newRow.getDatajson());
        JSONObject ticket = out.getJSONArray("sharedTickets").getJSONObject(0);
        //真机回归点：共评票 groupId/gitemId 必须全部落到新 ID，不得残留源挂接 ID
        assertEquals(newShared.getId(), ticket.getString("groupId"));
        assertEquals(newGi2.getId(), ticket.getJSONArray("items").getJSONObject(0).getString("gitemId"));
        assertEquals("NONE", ticket.getString("unitId"));
        assertFalse(newRow.getDatajson().contains("gi2"), "DATAJSON 不得残留源挂接 ID");
        assertFalse(newRow.getDatajson().contains("\"g5\""), "DATAJSON 不得残留源组 ID");
    }

    @Test
    void rejectWhenProkeyDuplicated() {
        stubFullSource();
        when(perfProjectDao.findByProkey("new_pro")).thenReturn(new PerfProject());
        assertThrows(RuntimeException.class, () -> service.clone("src-proj", dto()));
    }

    @Test
    void rejectWhenSourceMissing() {
        when(perfProjectDao.findById("gone")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.clone("gone", dto()));
    }

    @Test
    void rejectWhenNameBlank() {
        stubFullSource();
        PerfProjectCopyDto dto = dto();
        dto.setName("   ");
        assertThrows(RuntimeException.class, () -> service.clone("src-proj", dto));
    }

    @Test
    void rejectWhenCategoryMissing() {
        stubFullSource();
        when(perfPtypeDao.findById("ctg-x")).thenReturn(null);
        PerfProjectCopyDto dto = dto();
        dto.setCategoryid("ctg-x");
        assertThrows(RuntimeException.class, () -> service.clone("src-proj", dto));
    }

    @Test
    void staticJsonRewritersCoverEdgeShapes() {
        Map<String, String> gitemMap = Map.of("gi1", "new-gi1");
        Map<String, String> unitMap = Map.of("u1", "new-u1");
        Map<String, String> groupMap = Map.of("g3", "new-g3");

        //空值透传
        assertNull(PerfProjectCloneService.rewriteGitemKeyedJson(null, gitemMap, "x"));
        //NONE EVALREF 原样
        assertEquals("NONE", PerfProjectCloneService.rewriteEvalRef("1", "NONE", Map.of(), gitemMap));
        //活配置映射缺失抛错（不产坏副本）
        assertThrows(RuntimeException.class,
                () -> PerfProjectCloneService.rewriteGitemKeyedJson("{\"ghost\":{\"values\":[]}}", gitemMap, "共填"));
        assertThrows(RuntimeException.class, () -> PerfProjectCloneService.rewriteEvalRef("6",
                "{\"raterGroupId\":\"ghost\",\"name\":\"x\"}", Map.of(), gitemMap));

        //引用组 refScores 形状（无 tickets/sharedTickets）原样不动
        String refShape = "{\"refScores\":{\"p1\":{\"other_pro\":[90]}}}";
        assertEquals(refShape, PerfProjectCloneService.rewriteTdataDataJson(refShape, groupMap, gitemMap, unitMap));

        //共评组 sharedTickets 形状：groupId/gitemId 重映，unitId=NONE 占位不动
        Map<String, String> groupMap2 = Map.of("g5", "new-g5");
        Map<String, String> gitemMap2 = Map.of("gi2", "new-gi2");
        String sharedShape = "{\"sharedTickets\":[{\"objkey\":\"sysadmin\",\"groupId\":\"g5\","
                + "\"unitId\":\"NONE\",\"raterKey\":\"SHARED\","
                + "\"items\":[{\"gitemId\":\"gi2\",\"rows\":[{\"dynId\":\"NONE\",\"values\":{\"v1\":88}}]}]}]}";
        JSONObject sharedOut = JSON.parseObject(
                PerfProjectCloneService.rewriteTdataDataJson(sharedShape, groupMap2, gitemMap2, Map.of()));
        JSONObject st = sharedOut.getJSONArray("sharedTickets").getJSONObject(0);
        assertEquals("new-g5", st.getString("groupId"));
        assertEquals("NONE", st.getString("unitId"));
        assertEquals("SHARED", st.getString("raterKey"));
        assertEquals("new-gi2", st.getJSONArray("items").getJSONObject(0).getString("gitemId"));
    }

    @Test
    void cloneRemapsVetojsonScopeToNewGroupIds() {
        stubFullSource();
        //覆盖 stubFullSource 的挂接清单：一条带加减分（作用域=根组 g1）、一条仅打标（无 action）
        PerfGitem vetoItem = new PerfGitem();
        vetoItem.setId("gi-v");
        vetoItem.setState("1");
        vetoItem.setProjectid("src-proj");
        vetoItem.setGroupid("g3");
        vetoItem.setIndid("ind-v");
        vetoItem.setDynamicadd("0");
        vetoItem.setVeto("1");
        vetoItem.setVetojson("{\"trigger\":{\"type\":\"option\",\"valueKey\":\"v1\",\"optValue\":\"opt1\"},"
                + "\"action\":{\"scope\":\"g1\",\"op\":\"add\",\"value\":-5},\"review\":false}");
        vetoItem.setSortcode(1);
        PerfGitem reviewItem = new PerfGitem();
        reviewItem.setId("gi-r");
        reviewItem.setState("1");
        reviewItem.setProjectid("src-proj");
        reviewItem.setGroupid("g3");
        reviewItem.setIndid("ind-r");
        reviewItem.setDynamicadd("0");
        reviewItem.setVeto("1");
        reviewItem.setVetojson("{\"trigger\":{\"type\":\"number\",\"valueKey\":\"v1\",\"min\":60},\"review\":true}");
        reviewItem.setSortcode(2);
        //保留 stubFullSource 单元引用的 gi1（6 型共填配置/7 型取数 EVALREF 都指向它），否则映射账缺失
        PerfGitem baseItem = new PerfGitem();
        baseItem.setId("gi1");
        baseItem.setState("1");
        baseItem.setProjectid("src-proj");
        baseItem.setGroupid("g3");
        baseItem.setIndid("ind-1");
        baseItem.setDynamicadd("0");
        baseItem.setVeto("0");
        baseItem.setSortcode(3);
        when(perfGitemDao.findAllByProject("src-proj"))
                .thenReturn(List.of(vetoItem, reviewItem, baseItem));

        service.clone("src-proj", dto());

        PerfGroup newRoot = groupStore.values().stream().filter(g -> "g001".equals(g.getGrpkey())).findFirst().orElseThrow();
        PerfGitem newVeto = gitemStore.values().stream().filter(g -> "ind-v".equals(g.getIndid())).findFirst().orElseThrow();
        PerfGitem newReview = gitemStore.values().stream().filter(g -> "ind-r".equals(g.getIndid())).findFirst().orElseThrow();

        //真机回归点（评审 S3）：action.scope 必须重映到新根组 ID，源组 ID 零残留
        JSONObject vetoJson = JSON.parseObject(newVeto.getVetojson());
        assertEquals(newRoot.getId(), vetoJson.getJSONObject("action").getString("scope"));
        assertEquals("add", vetoJson.getJSONObject("action").getString("op"));
        assertFalse(newVeto.getVetojson().contains("\"g1\""), "VETOJSON 不得残留源组 ID");
        //仅打标规则无 action，结构原样保留
        JSONObject reviewJson = JSON.parseObject(newReview.getVetojson());
        assertTrue(reviewJson.getBoolean("review"));
        assertNull(reviewJson.get("action"));
    }

    @Test
    void vetoAndJsonRewritersGuardBadShapesAndPreserveUnknownKeys() {
        //空值透传
        assertNull(PerfProjectCloneService.rewriteVetojson(null, Map.of()));
        //仅打标（无 action）原样
        String reviewOnly = "{\"trigger\":{\"type\":\"number\",\"valueKey\":\"v1\",\"min\":60},\"review\":true}";
        assertEquals(reviewOnly, PerfProjectCloneService.rewriteVetojson(reviewOnly, Map.of()));
        //作用域重映且源 ID 不残留
        String remapped = PerfProjectCloneService.rewriteVetojson(
                "{\"trigger\":{},\"action\":{\"scope\":\"g1\",\"op\":\"setto\",\"value\":0},\"review\":false}",
                Map.of("g1", "new-g1"));
        assertTrue(remapped.contains("new-g1"));
        assertFalse(remapped.contains("\"g1\""));
        //映射缺失抛错（活配置不允许悬空）
        assertThrows(RuntimeException.class, () -> PerfProjectCloneService.rewriteVetojson(
                "{\"action\":{\"scope\":\"ghost\"}}", Map.of()));
        //坏 JSON 给中文上下文而非裸 fastjson 异常
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> PerfProjectCloneService.rewriteVetojson("{bad", Map.of()));
        assertTrue(ex.getMessage().contains("跨级加减分规则"));
        assertThrows(RuntimeException.class,
                () -> PerfProjectCloneService.rewriteGitemKeyedJson("oops", Map.of(), "共填"));
        //EVALREF 只翻译目标键，未知键保留（防将来加字段被静默丢弃）
        String r6 = PerfProjectCloneService.rewriteEvalRef("6",
                "{\"raterGroupId\":\"rg1\",\"name\":\"n\",\"future\":\"x\"}",
                Map.of("rg1", "rg-new"), Map.of());
        JSONObject o6 = JSON.parseObject(r6);
        assertEquals("rg-new", o6.getString("raterGroupId"));
        assertEquals("x", o6.getString("future"));
        //7 型缺 items 显式报错
        assertThrows(RuntimeException.class,
                () -> PerfProjectCloneService.rewriteEvalRef("7", "{\"name\":\"x\"}", Map.of(), Map.of()));
    }

    @Test
    void followSourceCategoryFallsBackToNoneWhenDeleted() {
        stubFullSource();
        //源分类已删除：跟随（dto 不传分类）回落 NONE，不写悬空 ID
        sourceProject.setCategoryid("ctg-gone");
        when(perfPtypeDao.findById("ctg-gone")).thenReturn(null);
        PerfProject target = service.clone("src-proj", dto());
        assertEquals("NONE", target.getCategoryid());

        //源分类有效：跟随源分类
        org.farm2.perf.domain.PerfPtype ptype = new org.farm2.perf.domain.PerfPtype();
        ptype.setId("ctg-ok");
        ptype.setState("1");
        when(perfPtypeDao.findById("ctg-ok")).thenReturn(ptype);
        sourceProject.setCategoryid("ctg-ok");
        PerfProject target2 = service.clone("src-proj", dto());
        assertEquals("ctg-ok", target2.getCategoryid());
    }

    @Test
    void cloneMethodCarriesTransactionalRollbackGuard() throws Exception {
        //防 @Transactional 被误删/传播级别改错：回滚语义无 Mockito 信号，用反射钉住注解契约
        org.springframework.transaction.annotation.Transactional tx = PerfProjectCloneService.class
                .getMethod("clone", String.class, PerfProjectCopyDto.class)
                .getAnnotation(org.springframework.transaction.annotation.Transactional.class);
        assertNotNull(tx);
        assertEquals(Exception.class, tx.rollbackFor()[0]);
    }
}
