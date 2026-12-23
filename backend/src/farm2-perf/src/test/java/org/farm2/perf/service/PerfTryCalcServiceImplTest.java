package org.farm2.perf.service;

import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfTdataDao;
import org.farm2.perf.dao.PerfTdataGroupDao;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.impl.PerfTryCalcServiceImpl;
import org.farm2.perf.service.impl.SchemeSnapshotLoader;
import org.farm2.perf.service.impl.TdataTryAssembly;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

/**
 * PerfTryCalcServiceImpl 装配链测试（P3-F6a，详设 §2.3/§15）：mock SchemeSnapshotLoader
 * 供手工 Scheme（复用 F2 黄金夹具形状），真跑 引擎+预检+偏差告警+子树过滤。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfTryCalcServiceImplTest {

    @Mock
    private PerfTdataDao perfTdataDao;
    @Mock
    private PerfTdataGroupDao perfTdataGroupDao;
    @Mock
    private PerfGroupDao perfGroupDao;
    @Mock
    private SchemeSnapshotLoader schemeSnapshotLoader;
    /**无依赖纯逻辑件（叶子/偏差/逐人视图）：真实例，@InjectMocks 注入*/
    @Spy
    private TdataTryAssembly assembly = new TdataTryAssembly();

    @InjectMocks
    private PerfTryCalcServiceImpl service;

    private Scheme scheme;
    private PerfTdata set;

    @BeforeEach
    void setUp() {
        scheme = buildScheme();
        set = new PerfTdata();
        set.setId("t1");
        set.setProjectid("p1");
        set.setState("1");
        set.setSetname("正常场景");
        when(perfTdataDao.findById("t1")).thenReturn(set);
        when(schemeSnapshotLoader.load(eq("p1"), any())).thenReturn(scheme);
        when(schemeSnapshotLoader.buildUniverse(any())).thenReturn(Map.of());
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    /** 根组 g001(weighted_sum) → 评价组 ge(weight=100, itemagg=weighted_sum) + 单元 u1(avg)，两指标 60/40 */
    private Scheme buildScheme() {
        Scheme s = new Scheme();
        s.setProjectId("p1");
        s.setNoGrade(true);

        Scheme.Group root = new Scheme.Group();
        root.setId("gr");
        root.setGrpkey("g001");
        root.setName("总分");
        root.setGrouptype("1");
        root.setParentId("NONE");
        root.setTreecode("gr");
        root.setChildaggr("weighted_sum");

        Scheme.Group ge = new Scheme.Group();
        ge.setId("ge");
        ge.setGrpkey("ge");
        ge.setName("服务对象评价");
        ge.setGrouptype("2");
        ge.setParentId("gr");
        ge.setTreecode("grge");
        ge.setWeight(new BigDecimal("100"));
        ge.setChildaggr("weighted_sum");

        Scheme.Unit u1 = new Scheme.Unit();
        u1.setId("u1");
        u1.setGroupId("ge");
        u1.setUnitkey("self");
        u1.setName("自评");
        u1.setWeight(new BigDecimal("100"));
        u1.setUnitaggr("avg");
        u1.setSkipped(false);

        Scheme.Gitem g1 = gitem("i1", "ge", "work", new BigDecimal("60"));
        Scheme.Gitem g2 = gitem("i2", "ge", "attitude", new BigDecimal("40"));

        s.setGroups(new ArrayList<>(List.of(root, ge)));
        s.setUnits(new ArrayList<>(List.of(u1)));
        s.setGitems(new ArrayList<>(List.of(g1, g2)));
        s.setRefs(new ArrayList<>());
        s.setParamDefs(new ArrayList<>());
        s.ensureIndexes();
        return s;
    }

    private Scheme.Gitem gitem(String id, String gid, String indkey, BigDecimal weight) {
        Scheme.Gitem g = new Scheme.Gitem();
        g.setId(id);
        g.setGroupId(gid);
        g.setIndkey(indkey);
        g.setIndname(indkey);
        g.setWeight(weight);
        g.setDynamicadd("0");
        Scheme.Indicator ind = new Scheme.Indicator();
        ind.setIndid("ind_" + id);
        ind.setIndkey(indkey);
        g.setIndicator(ind);
        Scheme.ValueDef v = new Scheme.ValueDef();
        v.setValuekey("score");
        v.setName("分值");
        v.setValuetype("3");
        v.setScale(2);
        g.setValues(List.of(v));
        return g;
    }

    private PerfTdataGroup evalRow(String ticketsJson) {
        PerfTdataGroup row = new PerfTdataGroup();
        row.setId("r1");
        row.setTdataid("t1");
        row.setGroupid("ge");
        row.setProjectid("p1");
        row.setDatajson("{\"skippedUnitIds\":[],\"tickets\":" + ticketsJson + "}");
        return row;
    }

    /** 张三 单元u1 一票：i1=80 i2=60 → 票分 80*0.6+60*0.4=72 → 组分/总分 72 */
    private String oneTicket() {
        return "[{\"objkey\":\"张三\",\"groupId\":\"ge\",\"unitId\":\"u1\",\"raterKey\":\"lisi\","
                + "\"items\":["
                + "{\"gitemId\":\"i1\",\"indkey\":\"work\",\"rows\":[{\"dynId\":\"NONE\",\"values\":{\"score\":80}}]},"
                + "{\"gitemId\":\"i2\",\"indkey\":\"attitude\",\"rows\":[{\"dynId\":\"NONE\",\"values\":{\"score\":60}}]}"
                + "]}]";
    }

    /*--------------------------------- 评价组运算 ---------------------------------*/

    @Test
    @SuppressWarnings("unchecked")
    void evalGroupTrycalcComputesPerPersonTree() {
        set.setPersonjson("{\"persons\":[{\"objkey\":\"张三\"}]}");
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of(evalRow(oneTicket())));
        PerfGroup ge = new PerfGroup();
        ge.setId("ge");
        ge.setProjectid("p1");
        ge.setState("1");
        ge.setGrouptype("2");
        when(perfGroupDao.findById("ge")).thenReturn(ge);

        Map<String, Object> resp = service.trycalc("p1", "t1", "ge", false);
        List<Map<String, Object>> persons = (List<Map<String, Object>>) resp.get("persons");
        assertEquals(1, persons.size());
        assertEquals("张三", persons.get(0).get("objkey"));
        assertTrue((Boolean) persons.get(0).get("computable"), "应可计算");
        assertEquals(0, new BigDecimal("72").compareTo(
                (BigDecimal) persons.get(0).get("totalScore")), "总分应为 72");
        //子树过滤：评价组子树只含自身
        Map<String, Object> groupTotals = (Map<String, Object>) persons.get(0).get("groupTotals");
        assertTrue(groupTotals.containsKey("ge"), "应含本组组分");
        assertFalse(groupTotals.containsKey("g001"), "评价组运算不应带根组键");
        List<Map<String, Object>> drift = (List<Map<String, Object>>) resp.get("driftWarnings");
        assertTrue(drift.isEmpty(), "无结构偏差:" + drift);
    }

    @Test
    @SuppressWarnings("unchecked")
    void evalGroupTrycalcReportsPendingWithoutTickets() {
        set.setPersonjson("{\"persons\":[{\"objkey\":\"张三\"}]}");
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of());
        PerfGroup ge = new PerfGroup();
        ge.setId("ge");
        ge.setProjectid("p1");
        ge.setState("1");
        ge.setGrouptype("2");
        when(perfGroupDao.findById("ge")).thenReturn(ge);

        Map<String, Object> resp = service.trycalc("p1", "t1", "ge", false);
        List<Map<String, Object>> persons = (List<Map<String, Object>>) resp.get("persons");
        //叶子组不设闸（R17）：无票走引擎原生 pending
        assertEquals("NO_VOTE", persons.get(0).get("pendingReason"));
        assertFalse((Boolean) persons.get(0).get("computable"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void trycalcEmitsDriftWarningsForDeletedGitem() {
        set.setPersonjson("{\"persons\":[{\"objkey\":\"张三\"}]}");
        String stale = "[{\"objkey\":\"张三\",\"groupId\":\"ge\",\"unitId\":\"u1\",\"raterKey\":\"lisi\","
                + "\"items\":[{\"gitemId\":\"iGone\",\"rows\":[{\"dynId\":\"NONE\",\"values\":{\"score\":80}}]}]}]";
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of(evalRow(stale)));
        PerfGroup ge = new PerfGroup();
        ge.setId("ge");
        ge.setProjectid("p1");
        ge.setState("1");
        ge.setGrouptype("2");
        when(perfGroupDao.findById("ge")).thenReturn(ge);

        Map<String, Object> resp = service.trycalc("p1", "t1", "ge", false);
        List<org.farm2.perf.engine.model.EngineOutput.Warning> drift =
                (List<org.farm2.perf.engine.model.EngineOutput.Warning>) resp.get("driftWarnings");
        assertFalse(drift.isEmpty(), "应产生偏差告警");
        String msg = drift.get(0).getMessage();
        assertTrue(msg.contains("已删除的挂接指标"), "告警应指向已删挂接，实际:" + msg);
    }

    /*--------------------------------- 聚合组预检（R17） ---------------------------------*/

    @Test
    void aggregateTrycalcBlockedWithoutLeafData() {
        set.setPersonjson("{\"persons\":[{\"objkey\":\"张三\"}]}");
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of());
        PerfGroup root = new PerfGroup();
        root.setId("gr");
        root.setProjectid("p1");
        root.setState("1");
        root.setGrouptype("1");
        when(perfGroupDao.findById("gr")).thenReturn(root);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.trycalc("p1", "t1", "gr", false));
        assertTrue(ex.getMessage().contains("还没有测试数据"), "应报叶子缺失，实际:" + ex.getMessage());
    }

    @Test
    @SuppressWarnings("unchecked")
    void aggregateTrycalcForceBypassesPrecheck() {
        set.setPersonjson("{\"persons\":[{\"objkey\":\"张三\"}]}");
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of());
        PerfGroup root = new PerfGroup();
        root.setId("gr");
        root.setProjectid("p1");
        root.setState("1");
        root.setGrouptype("1");
        when(perfGroupDao.findById("gr")).thenReturn(root);

        //force=强制运算（预演缺值场景）：不抛错，缺值者 pending
        Map<String, Object> resp = service.trycalc("p1", "t1", "gr", true);
        List<Map<String, Object>> persons = (List<Map<String, Object>>) resp.get("persons");
        assertEquals("NO_VOTE", persons.get(0).get("pendingReason"));
        Map<String, Object> coverage = (Map<String, Object>) resp.get("coverage");
        assertEquals(1, ((Number) coverage.get("leafTotal")).intValue());
        assertEquals(0, ((Number) coverage.get("leafWithData")).intValue());
    }

    @Test
    @SuppressWarnings("unchecked")
    void aggregateTrycalcComputesRootTotalWhenLeavesCovered() {
        set.setPersonjson("{\"persons\":[{\"objkey\":\"张三\"}]}");
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of(evalRow(oneTicket())));
        PerfGroup root = new PerfGroup();
        root.setId("gr");
        root.setProjectid("p1");
        root.setState("1");
        root.setGrouptype("1");
        when(perfGroupDao.findById("gr")).thenReturn(root);

        Map<String, Object> resp = service.trycalc("p1", "t1", "gr", false);
        List<Map<String, Object>> persons = (List<Map<String, Object>>) resp.get("persons");
        assertEquals(0, new BigDecimal("72").compareTo((BigDecimal) persons.get(0).get("totalScore")),
                "根组总分应为 72");
        //聚合组子树=根组+评价组，两键都应下发
        Map<String, Object> groupTotals = (Map<String, Object>) persons.get(0).get("groupTotals");
        assertTrue(groupTotals.containsKey("g001") && groupTotals.containsKey("ge"));
        Map<String, Object> coverage = (Map<String, Object>) resp.get("coverage");
        assertEquals(1, ((Number) coverage.get("leafWithData")).intValue());
    }

    /**根组公式引用缺数子组（grp.g2key.total*0.7）：不得抛 Aviator 算术异常，按缺数置 null（pending）*/
    @Test
    @SuppressWarnings("unchecked")
    void rootFormulaReferencingMissingChildDoesNotThrow() {
        //补第二个评价组 g2（无任何数据），根改公式引用它
        Scheme.Group g2 = new Scheme.Group();
        g2.setId("g2");
        g2.setGrpkey("g2key");
        g2.setName("无数据组");
        g2.setGrouptype("2");
        g2.setParentId("gr");
        g2.setWeight(new BigDecimal("100"));
        g2.setChildaggr("weighted_sum");
        g2.setTreecode("grg2");
        scheme.getGroups().add(g2);
        scheme.ensureIndexes();
        Scheme.Group rootGroup = scheme.getGroups().stream()
                .filter(x -> "NONE".equals(x.getParentId())).findFirst().orElseThrow();
        rootGroup.setChildaggr("formula");
        rootGroup.setFormula("grp.g2key.total * 0.7");

        set.setPersonjson("{\"persons\":[{\"objkey\":\"张三\"}]}");
        when(perfTdataDao.findById("t1")).thenReturn(set);
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of(evalRow(oneTicket())));
        PerfGroup rootRow = new PerfGroup();
        rootRow.setId("gr");
        rootRow.setProjectid("p1");
        rootRow.setState("1");
        rootRow.setGrouptype("1");
        when(perfGroupDao.findById("gr")).thenReturn(rootRow);

        //force 跳过完整性预检，直驱引擎验证：缺数子组被公式引用不抛 Aviator 异常
        Map<String, Object> resp = service.trycalc("p1", "t1", "gr", true);
        List<Map<String, Object>> persons = (List<Map<String, Object>>) resp.get("persons");
        //不抛栈；缺数子组被公式引用→根总分 null（pending 承接），HTTP 不 500
        assertNull(persons.get(0).get("totalScore"));
    }

    /**指标项有权重缺失：指标项分算得出但样本分空→WEIGHT_MISSING 诊断（而非笼统无有效样本）*/
    @Test
    @SuppressWarnings("unchecked")
    void weightMissingProducesHint() {
        set.setPersonjson("{\"persons\":[{\"objkey\":\"张三\"}]}");
        scheme.getGitems().forEach(g -> g.setWeight(null));
        when(perfTdataDao.findById("t1")).thenReturn(set);
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of(evalRow(oneTicket())));
        PerfGroup ge = new PerfGroup();
        ge.setId("ge");
        ge.setProjectid("p1");
        ge.setState("1");
        ge.setGrouptype("2");
        when(perfGroupDao.findById("ge")).thenReturn(ge);

        Map<String, Object> resp = service.trycalc("p1", "t1", "ge", false);
        List<Map<String, Object>> persons = (List<Map<String, Object>>) resp.get("persons");
        List<EngineOutput.Warning> warnings = (List<EngineOutput.Warning>)
                persons.get(0).get("warnings");
        assertTrue(warnings.stream().anyMatch(w -> "WEIGHT_MISSING".equals(w.getCode())
                && w.getMessage().contains("权重未配")),
                "应给出指标权重未配诊断");
    }

    /*--------------------------------- 归属防跨项目 ---------------------------------*/

    @Test
    void trycalcRejectsSetOfOtherProject() {
        set.setProjectid("p2");
        assertThrows(RuntimeException.class, () -> service.trycalc("p1", "t1", "ge", false));
    }
}
