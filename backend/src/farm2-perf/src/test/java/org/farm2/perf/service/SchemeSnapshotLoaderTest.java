package org.farm2.perf.service;

import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.impl.SchemeSnapshotLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

/**
 * SchemeSnapshotLoader 装配测试（P3-F6a）：DAO→Scheme 映射/根组 NONE 语义/
 * ratablejson 可评宇宙解析/treecode 子树/参数声明汇总（Mockito 无 DB）。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SchemeSnapshotLoaderTest {

    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfGroupDao perfGroupDao;
    @Mock
    private PerfEunitDao perfEunitDao;
    @Mock
    private PerfGitemDao perfGitemDao;
    @Mock
    private PerfIndicatorDao perfIndicatorDao;
    @Mock
    private PerfIvalueDao perfIvalueDao;
    @Mock
    private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Mock
    private org.farm2.perf.dao.PerfRaterGroupDao perfRaterGroupDao;

    @InjectMocks
    private SchemeSnapshotLoader loader;

    @BeforeEach
    void setUp() {
        PerfProject project = new PerfProject();
        project.setId("p1");
        project.setState("1");
        project.setProkey("demo");
        project.setNograde("0");
        project.setGradejson("{}");
        when(perfProjectDao.findById("p1")).thenReturn(project);
        //被引项目（prokey 解析用）
        PerfProject refed = new PerfProject();
        refed.setId("p2");
        refed.setState("1");
        refed.setProkey("hist");
        when(perfProjectDao.findById("p2")).thenReturn(refed);

        PerfGroup root = group("gr", "NONE", "g001", "1", "gr");
        root.setParamjson(null);
        PerfGroup ge = group("ge", "gr", "ge", "2", "grge");
        ge.setParamjson("[{\"key\":\"hist\",\"prokey\":\"hist\",\"refprojectid\":\"p2\","
                + "\"instaggr\":\"avg\",\"missingpolicy\":\"zero\"}]");
        PerfGroup gr = group("gr3", "gr", "ref", "3", "grgr3");
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(root, ge, gr));
        when(perfGroupDao.findById("gr")).thenReturn(root);
        when(perfGroupDao.findById("ge")).thenReturn(ge);
        when(perfGroupDao.findById("gr3")).thenReturn(gr);

        PerfEunit u1 = new PerfEunit();
        u1.setId("u1");
        u1.setGroupid("ge");
        u1.setUnitkey("self");
        u1.setUnitaggr("avg");
        u1.setRatablejson("{\"gi1\":{\"echo\":[\"v2\"],\"values\":[\"v1\"]}}");
        when(perfEunitDao.findAllByProject("p1")).thenReturn(List.of(u1));

        PerfGitem gi1 = new PerfGitem();
        gi1.setId("gi1");
        gi1.setGroupid("ge");
        gi1.setIndid("i1");
        gi1.setWeight(new BigDecimal("60"));
        gi1.setScoreformula("{v1}*2");
        when(perfGitemDao.findAllByProject("p1")).thenReturn(List.of(gi1));

        PerfIndicator ind = new PerfIndicator();
        ind.setId("i1");
        ind.setIndkey("work");
        ind.setScoreformula("{v1}");
        when(perfIndicatorDao.findByIds(List.of("i1"))).thenReturn(List.of(ind));

        PerfIvalue v1 = new PerfIvalue();
        v1.setIndid("i1");
        v1.setValuekey("v1");
        v1.setValuetype("3");
        PerfIvalue v2 = new PerfIvalue();
        v2.setIndid("i1");
        v2.setValuekey("v2");
        v2.setValuetype("11");
        v2.setOptions("[{\"label\":\"优\",\"value\":\"opt_a\",\"score\":100}]");
        when(perfIvalueDao.findByIndids(List.of("i1"))).thenReturn(List.of(v1, v2));

        PerfGroupRefproject refLine = new PerfGroupRefproject();
        refLine.setGroupid("gr3");
        refLine.setRefprojectid("p2");
        refLine.setInstaggr("last");
        refLine.setMissingpolicy("zero");
        refLine.setWeight(new BigDecimal("100"));
        when(perfGroupRefprojectDao.findAllByProject("p1")).thenReturn(List.of(refLine));
        when(perfRaterGroupDao.findByProject("p1")).thenReturn(List.of());
    }

    private PerfGroup group(String id, String parent, String key, String type, String treecode) {
        PerfGroup g = new PerfGroup();
        g.setId(id);
        g.setProjectid("p1");
        g.setState("1");
        g.setParentid(parent);
        g.setGrpkey(key);
        g.setGrouptype(type);
        g.setTreecode(treecode);
        g.setChildaggr("weighted_sum");
        return g;
    }

    @Test
    void loadMapsAllSections() {
        Scheme scheme = loader.load("p1", Set.of());
        assertEquals("demo", scheme.getProkey());
        assertFalse(scheme.isNoGrade());
        assertEquals(3, scheme.getGroups().size());
        assertEquals(1, scheme.getUnits().size());
        assertEquals(1, scheme.getGitems().size());
        assertEquals(1, scheme.getRefs().size());
        //便捷索引就绪
        assertNotNull(scheme.groupById.get("ge"));
        assertEquals(1, scheme.unitsByGroup.get("ge").size());
        assertEquals("gi1", scheme.gitemById.get("gi1").getId());
        //挂接合并：indkey/values/scoreformula 覆盖/指标库公式
        Scheme.Gitem gi = scheme.gitemById.get("gi1");
        assertEquals("work", gi.getIndkey());
        assertEquals("{v1}*2", gi.getScoreFormulaOverride());
        assertEquals("{v1}", gi.getIndicator().getScoreformula());
        assertEquals(2, gi.getValues().size());
        assertEquals(1, gi.getValues().get(1).getOptions().size());
        //引用行：refprojectid→prokey 解析
        assertEquals("hist", scheme.getRefs().get(0).getProkey());
        assertEquals("last", scheme.getRefs().get(0).getInstaggr());
        //参数声明汇总（项目级命名空间）
        assertEquals(1, scheme.getParamDefs().size());
        assertEquals("hist", scheme.getParamDefs().get(0).getKey());
    }

    @Test
    void loadMaterializesSkippedUnits() {
        Scheme scheme = loader.load("p1", Set.of("u1"));
        assertTrue(scheme.getUnits().get(0).isSkipped());
    }

    @Test
    void buildUniverseParsesRatablejson() {
        Scheme scheme = loader.load("p1", Set.of());
        Map<String, Map<String, Set<String>>> universe = loader.buildUniverse(scheme);
        //u1 只评 gi1 的 v1（echo 值 v2 不入可评宇宙）
        assertEquals(Set.of("v1"), universe.get("u1").get("gi1"));
    }

    /*---------------- F7-S2 共评宇宙归并（纯 Scheme 入参，不触 DAO） ----------------*/

    private Scheme.Unit sharedUnit(String id, String groupId) {
        Scheme.Unit u = new Scheme.Unit();
        u.setId(id);
        u.setGroupId(groupId);
        u.setUnitkey(id);
        return u;
    }

    private Scheme.Gitem schemeGitem(String id, String groupId) {
        Scheme.Gitem gi = new Scheme.Gitem();
        gi.setId(id);
        gi.setGroupId(groupId);
        gi.setIndkey(id);
        return gi;
    }

    private Scheme sharedUniverseScheme() {
        Scheme s = new Scheme();
        Scheme.Group g4 = new Scheme.Group();
        g4.setId("g4");
        g4.setGrpkey("g4");
        g4.setGrouptype("4");
        Scheme.Group g2 = new Scheme.Group();
        g2.setId("g2");
        g2.setGrpkey("g2");
        g2.setGrouptype("2");
        s.setGroups(List.of(g4, g2));
        s.setUnits(List.of(sharedUnit("ua", "g4"), sharedUnit("ub", "g4"), sharedUnit("ue", "g2")));
        s.setGitems(List.of(schemeGitem("gi1", "g4"), schemeGitem("gi2", "g4"), schemeGitem("gi3", "g4")));
        s.setRefs(List.of());
        s.setParamDefs(List.of());
        s.ensureIndexes();
        return s;
    }

    @Test
    void buildSharedUniverseMergesChannelsWithUnionAndWildcardAndEmptySet() {
        Scheme s = sharedUniverseScheme();
        Map<String, Map<String, Set<String>>> unitUniverse = Map.of(
                "ua", Map.of("gi1", Set.of("v1", "v2"), "gi3", Set.of()),
                //ub 不含 gi2=该通道对 gi2 缺省（全可评）；gi3 同样空集
                "ub", Map.of("gi1", Set.of("v2", "v3"), "gi3", Set.of()));

        Map<String, Map<String, Set<String>>> out = loader.buildSharedUniverse(s, unitUniverse);

        //环评组不入结果
        assertFalse(out.containsKey("g2"));
        Map<String, Set<String>> merged = out.get("g4");
        assertNotNull(merged);
        //显式配置取并集
        assertEquals(Set.of("v1", "v2", "v3"), merged.get("gi1"));
        //任一通道缺省的挂接不放键=组级全可评
        assertFalse(merged.containsKey("gi2"));
        //全通道空集=不评（保留空集，区别于缺省）
        assertTrue(merged.get("gi3").isEmpty());
    }

    @Test
    void buildSharedUniverseChannelWithoutConfigMakesWholeGroupWildcard() {
        Scheme s = sharedUniverseScheme();
        //只配 ua，ub 整体未配 ratablejson（unitUniverse 无键）→ 整组全可评（null）
        Map<String, Map<String, Set<String>>> unitUniverse = Map.of(
                "ua", Map.of("gi1", Set.of("v1")));

        Map<String, Map<String, Set<String>>> out = loader.buildSharedUniverse(s, unitUniverse);

        assertNull(out.get("g4"));
    }

    @Test
    void buildSharedUniverseNoUnitsMeansAllWritable() {
        Scheme s = sharedUniverseScheme();
        s.setUnits(List.of());
        Map<String, Map<String, Set<String>>> out =
                loader.buildSharedUniverse(s, Map.of());
        //无通道单元：每挂接键缺失=全可评（内层空 map 而非 null 组级标记）
        assertNotNull(out.get("g4"));
        assertTrue(out.get("g4").isEmpty());
    }

    /*---------------- F7-S4：7 型单元 EVALREF 合成宇宙（不产生 wildcard） ----------------*/

    private Scheme.Unit extractUnit(String id, String groupId, String evalref) {
        Scheme.Unit u = sharedUnit(id, groupId);
        u.setEvaltype("7");
        u.setEvalref(evalref);
        return u;
    }

    /** EVALREF v3 单挂接单槽文档 */
    private String extractRef(String gitemId, String valuekey) {
        return "{\"name\":\"数据提取\",\"items\":{\"" + gitemId + "\":{\"values\":{\""
                + valuekey + "\":{\"aggr\":\"sum\",\"missing\":\"block\",\"defval\":null}}}}}";
    }

    @Test
    void buildSharedUniverse_type7SlotsSynthesizedWithoutWildcard() {
        Scheme s = sharedUniverseScheme();
        //纯系统组：唯一通道是 7 型单元，接管 gi1.v9
        s.setUnits(List.of(extractUnit("uc", "g4", extractRef("gi1", "v9"))));
        s.ensureIndexes();

        Map<String, Map<String, Set<String>>> out = loader.buildSharedUniverse(s, Map.of());

        Map<String, Set<String>> g4 = out.get("g4");
        assertNotNull(g4, "纯 7 型组不得回落为组级 wildcard(null)");
        assertEquals(Set.of("v9"), g4.get("gi1"));
        //未接管挂接=空集（N20 不评），而非缺键被当成全可评必填
        assertTrue(g4.get("gi2").isEmpty());
        assertTrue(g4.get("gi3").isEmpty());
    }

    @Test
    void buildSharedUniverse_manualAndType7MergeAsUnion() {
        Scheme s = sharedUniverseScheme();
        Scheme.Unit ua = sharedUnit("ua", "g4");
        ua.setEvaltype("1");
        Scheme.Unit uc = extractUnit("uc", "g4", extractRef("gi1", "v9"));
        s.setUnits(List.of(ua, uc));
        s.ensureIndexes();
        //人工通道对 gi1/gi2 显式配置（不含 gi3=人工缺省，gi3 维持 wildcard 语义）
        Map<String, Map<String, Set<String>>> unitUniverse = Map.of(
                "ua", Map.of("gi1", Set.of("v1"), "gi2", Set.of("v2")));

        Map<String, Map<String, Set<String>>> out = loader.buildSharedUniverse(s, unitUniverse);

        Map<String, Set<String>> g4 = out.get("g4");
        assertNotNull(g4);
        //gi1：人工槽与系统槽并集
        assertEquals(Set.of("v1", "v9"), g4.get("gi1"));
        //gi2：人工显式槽保留，7 型未接管不炸开
        assertEquals(Set.of("v2"), g4.get("gi2"));
        //gi3：人工通道缺省=全可评（缺键），7 型不得把它收成空集
        assertFalse(g4.containsKey("gi3"));
    }

    @Test
    void buildUniverse_skipsType7UnitEvenIfRatableMisconfigured() {
        Scheme s = sharedUniverseScheme();
        Scheme.Unit uc = extractUnit("uc", "g4", extractRef("gi1", "v9"));
        //7 型保存期本就钉空 RATABLEJSON；即便误配也不得进入人工保存宇宙
        uc.setRatablejson("{\"gi1\":{\"values\":[\"v1\"]}}");
        s.setUnits(List.of(uc));
        s.ensureIndexes();

        Map<String, Map<String, Set<String>>> out = loader.buildUniverse(s);
        assertFalse(out.containsKey("uc"));
    }

    @Test
    void nonType6UnitKeepsNullMinrater() {
        //P4-F1：非 6 型单元不再有 MINRATER 列，Scheme 侧恒 null
        Scheme scheme = loader.load("p1", Set.of());
        assertNull(scheme.getUnits().get(0).getMinrater());
    }

    @Test
    void type6UnitMinraterBackfilledFromRaterGroup() {
        //装配映射是下限闸生效的唯一通道：6 型按 EVALREF.raterGroupId 从组回填
        PerfRaterGroup rg = new PerfRaterGroup();
        rg.setId("rg1");
        rg.setProjectid("p1");
        rg.setState("1");
        rg.setMinrater(3);
        when(perfRaterGroupDao.findByProject("p1")).thenReturn(List.of(rg));

        PerfEunit u6 = new PerfEunit();
        u6.setId("u6");
        u6.setGroupid("ge");
        u6.setUnitkey("peer");
        u6.setEvaltype("6");
        u6.setEvalref("{\"raterGroupId\":\"rg1\",\"name\":\"平级组\"}");
        u6.setUnitaggr("avg");
        when(perfEunitDao.findAllByProject("p1")).thenReturn(List.of(u6));

        Scheme scheme = loader.load("p1", Set.of());
        assertEquals(3, scheme.getUnits().get(0).getMinrater());
    }

    @Test
    void danglingRaterGroupRefBackfillsNull() {
        //悬空引用（组已删，保存/启动校验应拦；试算宽容）不炸，minrater=null 即无下限闸
        PerfEunit u6 = new PerfEunit();
        u6.setId("u6");
        u6.setGroupid("ge");
        u6.setUnitkey("peer");
        u6.setEvaltype("6");
        u6.setEvalref("{\"raterGroupId\":\"rgGone\",\"name\":\"已删组\"}");
        u6.setUnitaggr("avg");
        when(perfEunitDao.findAllByProject("p1")).thenReturn(List.of(u6));

        Scheme scheme = loader.load("p1", Set.of());
        assertNull(scheme.getUnits().get(0).getMinrater());
    }

    @Test
    void subtreeGroupIdsUsesTreecodePrefix() {
        Scheme scheme = loader.load("p1", Set.of());
        //根子树=全部；ge 子树=自身
        assertEquals(Set.of("gr", "ge", "gr3"), SchemeSnapshotLoader.subtreeGroupIds(scheme, "gr"));
        assertEquals(Set.of("ge"), SchemeSnapshotLoader.subtreeGroupIds(scheme, "ge"));
    }
}
