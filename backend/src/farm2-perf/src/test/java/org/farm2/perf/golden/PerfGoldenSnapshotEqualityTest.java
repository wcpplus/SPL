package org.farm2.perf.golden;

import com.alibaba.fastjson2.JSON;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.impl.ConfSnapshotParser;
import org.farm2.perf.service.impl.CycleSchemeAssembler;
import org.farm2.perf.service.impl.SchemeSnapshotLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * F3-1 M4 黄金例 G5：快照装配 Scheme vs Loader 装配 Scheme 字段相等（P4-详设 §20.6）。
 *
 * <p>同一规范方案走两条装配路：①ConfSnapshot 五段（已是 Scheme.* 类型）经
 * {@link CycleSchemeAssembler} 薄装配（周期冻结 CONFJSON 路）；②活配置表实体经
 * {@link SchemeSnapshotLoader} 三百行字段映射（试算路）。评审中等 5 要求：五段+skipped
 * 逐段显式断言、便捷索引只比键集，禁用 whole-object equals（Lombok equals 纳入工作内存 Map，
 * 且 fastjson 缺字段 null 与 List.of() 不 equals）。
 *
 * <p>覆盖已识别漂移点：noGrade String→bool、blank→List.of()、assist "1"→bool、
 * 6 型 minrater 从 360 组回填、showValue JSON→Map、skipped 运行期物化。
 */
@ExtendWith(MockitoExtension.class)
class PerfGoldenSnapshotEqualityTest {

    private static final String PROJECT = "p1";
    private static final String REF_PROJECT = "p2";

    @Mock PerfProjectDao perfProjectDao;
    @Mock PerfGroupDao perfGroupDao;
    @Mock PerfEunitDao perfEunitDao;
    @Mock PerfGitemDao perfGitemDao;
    @Mock PerfIndicatorDao perfIndicatorDao;
    @Mock PerfIvalueDao perfIvalueDao;
    @Mock PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Mock PerfRaterGroupDao perfRaterGroupDao;

    @InjectMocks
    private SchemeSnapshotLoader loader;

    //仅走 assemble(ConfSnapshot,Set) 纯函数入口，parser 不被触达，mock 即可（同 CycleSchemeAssemblerTest 范式）
    private final CycleSchemeAssembler assembler =
            new CycleSchemeAssembler(mock(ConfSnapshotParser.class));

    @BeforeEach
    void stub() {
        when(perfProjectDao.findById(PROJECT)).thenReturn(projectEntity());
        when(perfProjectDao.findById(REF_PROJECT)).thenReturn(refProjectEntity());
        when(perfGroupDao.findAllByProject(PROJECT)).thenReturn(List.of(rootEntity(), evalGroupEntity()));
        when(perfGroupDao.findById("g1")).thenReturn(evalGroupEntity());
        //loadParamDefs 遍历全部分组（含根组）；根组无 PARAMJSON，返回实体的 null 字段即可
        when(perfGroupDao.findById("g_root")).thenReturn(rootEntity());
        when(perfEunitDao.findAllByProject(PROJECT)).thenReturn(List.of(unit6Entity(), unit2Entity()));
        when(perfRaterGroupDao.findByProject(PROJECT)).thenReturn(List.of(raterGroupEntity()));
        when(perfGitemDao.findAllByProject(PROJECT)).thenReturn(List.of(dynamicGitemEntity(), staticGitemEntity()));
        when(perfIndicatorDao.findByIds(List.of("ind1", "ind2")))
                .thenReturn(List.of(indicator1(), indicator2()));
        when(perfIvalueDao.findByIndids(List.of("ind1", "ind2")))
                .thenReturn(List.of(scoreValue(), assistValue(), optionValue(), v2Value()));
        when(perfGroupRefprojectDao.findAllByProject(PROJECT)).thenReturn(List.of(refLineEntity()));
    }

    @Test
    void twoAssemblyPaths_produceFieldEqualSchemes() {
        Scheme viaSnapshot = assembler.assemble(canonicalSnapshot(), Set.of("u2"));
        Scheme viaLoader = loader.load(PROJECT, Set.of("u2"));

        //①项目段四字段（noGrade：实体 String "1" → bool）
        assertEquals(viaSnapshot.getProjectId(), viaLoader.getProjectId());
        assertEquals(viaSnapshot.getProkey(), viaLoader.getProkey());
        assertEquals(viaSnapshot.isNoGrade(), viaLoader.isNoGrade());
        assertTrue(viaLoader.isNoGrade());
        assertEquals(viaSnapshot.getGradeJson(), viaLoader.getGradeJson());

        //②分组段逐字段（含 refGroups blank→List.of 与封顶三列）
        assertEquals(2, viaLoader.getGroups().size());
        Scheme.Group rootA = viaSnapshot.groupById.get("g_root");
        Scheme.Group rootB = viaLoader.groupById.get("g_root");
        assertEquals(rootA.getGrpkey(), rootB.getGrpkey());
        assertEquals(rootA.getGrouptype(), rootB.getGrouptype());
        assertEquals(rootA.getParentId(), rootB.getParentId());
        assertEquals(0, rootA.getWeight().compareTo(rootB.getWeight()));
        assertEquals(0, rootA.getMaxscore().compareTo(rootB.getMaxscore()));
        assertEquals(0, rootA.getMinscore().compareTo(rootB.getMinscore()));
        assertEquals(0, rootA.getCapPlus().compareTo(rootB.getCapPlus()));
        assertEquals(0, rootA.getCapMinus().compareTo(rootB.getCapMinus()));
        assertEquals(rootA.getChildaggr(), rootB.getChildaggr());
        assertEquals(List.of("rg1"), rootB.getRefGroups());
        Scheme.Group g1b = viaLoader.groupById.get("g1");
        assertEquals("weighted_sum", g1b.getChildaggr());
        //评审中等5 漂移点：空白 refgroups 经 Loader 映射为 List.of() 而非 null
        assertTrue(g1b.getRefGroups().isEmpty());

        //③单元段（6 型 minrater 回填、echo 两字段、运行期四字段、skipped 物化）
        assertEquals(2, viaLoader.getUnits().size());
        Scheme.Unit u1a = viaSnapshot.unitsByGroup.get("g1").get(0);
        Scheme.Unit u1b = viaLoader.unitsByGroup.get("g1").get(0);
        assertEquals("u1", u1b.getId());
        assertEquals(u1a.getUnitkey(), u1b.getUnitkey());
        assertEquals(u1a.getEvaltype(), u1b.getEvaltype());
        assertEquals(u1a.getEvalref(), u1b.getEvalref());
        assertEquals(u1a.getFailsafe(), u1b.getFailsafe());
        assertEquals(u1a.getAnonymous(), u1b.getAnonymous());
        assertEquals(Integer.valueOf(3), u1b.getMinrater(), "6 型 minrater 须从 360 组回填");
        assertEquals(List.of("uk2"), u1b.getShowUnits(), "blank 解析须为 List.of 而非 null");
        assertEquals(Set.of("score"), u1b.getShowValues().get("gi1"));
        assertTrue(u1b.isShowRowLock());
        assertFalse(u1b.isSkipped(), "u1 不在 skipped 集");
        assertEquals(u1a.getRatablejson(), u1b.getRatablejson());

        Scheme.Unit u2b = viaLoader.unitsByGroup.get("g1").get(1);
        assertEquals("2", u2b.getEvaltype());
        assertNull(u2b.getMinrater(), "非 6 型不回填 minrater");
        assertTrue(u2b.getShowValues().isEmpty(), "空 SHOWVALUEJSON → 空 Map");
        assertTrue(u2b.isSkipped(), "u2 须物化 skipped=true");

        //④挂接段（动态标记/聚合/否决/覆盖公式 + 指标与值定义映射）
        assertEquals(2, viaLoader.getGitems().size());
        Scheme.Gitem gi1b = viaLoader.gitemById.get("gi1");
        Scheme.Gitem gi1a = viaSnapshot.gitemById.get("gi1");
        assertEquals("1", gi1b.getDynamicadd());
        assertEquals(gi1a.getAggrfunc(), gi1b.getAggrfunc());
        assertEquals("1", gi1b.getVeto());
        assertEquals(gi1a.getVetojson(), gi1b.getVetojson());
        assertEquals("i1", gi1b.getIndkey());
        assertEquals("指标一", gi1b.getIndname());
        assertEquals("{grp.unit.item.i1.score}", gi1b.getIndicator().getScoreformula());
        assertEquals(3, gi1b.getValues().size());
        Scheme.ValueDef scoreDef = gi1b.getValues().get(0);
        assertEquals("score", scoreDef.getValuekey());
        assertFalse(scoreDef.isAssist());
        assertEquals(0, scoreDef.getMinval().compareTo(BigDecimal.ZERO));
        assertEquals(0, scoreDef.getMaxval().compareTo(new BigDecimal("100")));
        Scheme.ValueDef assistDef = gi1b.getValues().get(1);
        assertTrue(assistDef.isAssist(), "isassist 字符串 1 → bool true");
        Scheme.ValueDef optDef = gi1b.getValues().get(2);
        assertEquals("11", optDef.getValuetype());
        assertEquals(1, optDef.getOptions().size());
        assertEquals("A", optDef.getOptions().get(0).getValue());
        assertEquals(0, optDef.getOptions().get(0).getScore().compareTo(new BigDecimal("100")));
        assertEquals("0", viaLoader.gitemById.get("gi2").getDynamicadd());

        //⑤引用段（refprojectid → 被引项目 prokey 解析）
        assertEquals(1, viaLoader.getRefs().size());
        Scheme.RefLine refB = viaLoader.getRefs().get(0);
        Scheme.RefLine refA = viaSnapshot.getRefs().get(0);
        assertEquals(refA.getGroupId(), refB.getGroupId());
        assertEquals("hc-pro", refB.getProkey());
        assertEquals(refA.getInstaggr(), refB.getInstaggr());
        assertEquals(refA.getMissingpolicy(), refB.getMissingpolicy());
        assertEquals(0, refA.getWeight().compareTo(refB.getWeight()));

        //⑥参数段（组 PARAMJSON 并集）
        assertEquals(1, viaLoader.getParamDefs().size());
        Scheme.ParamDef pdB = viaLoader.getParamDefs().get(0);
        assertEquals("hc", pdB.getKey());
        assertEquals("zero", pdB.getMissingpolicy());
        assertEquals("avg", pdB.getInstaggr());

        //⑦便捷索引只比键集（工作内存 Map，不参与 whole-equals）
        assertEquals(viaSnapshot.groupById.keySet(), viaLoader.groupById.keySet());
        assertEquals(viaSnapshot.gitemById.keySet(), viaLoader.gitemById.keySet());
        assertEquals(Set.of("g1"), viaLoader.unitsByGroup.keySet());
        assertEquals(Set.of("gi1", "gi2"), viaLoader.gitemsByGroup.get("g1").stream()
                .map(Scheme.Gitem::getId).collect(java.util.stream.Collectors.toSet()));
    }

    /*--------------------------------- 规范快照（A 路输入） ---------------------------------*/

    private ConfSnapshot canonicalSnapshot() {
        ConfSnapshot snap = new ConfSnapshot();
        ConfSnapshot.Project project = new ConfSnapshot.Project();
        project.setId(PROJECT);
        project.setProkey("demo");
        project.setNoGrade(true);
        project.setGradeJson("gjson");
        snap.setProject(project);

        Scheme.Group root = new Scheme.Group();
        root.setId("g_root");
        root.setGrpkey("g001");
        root.setName("总分");
        root.setGrouptype("1");
        root.setParentId("NONE");
        root.setWeight(new BigDecimal("100"));
        root.setMaxscore(new BigDecimal("100"));
        root.setMinscore(BigDecimal.ZERO);
        root.setCapPlus(new BigDecimal("10"));
        root.setCapMinus(new BigDecimal("5"));
        root.setChildaggr("weighted_sum");
        root.setRefGroups(List.of("rg1"));
        Scheme.Group g1 = new Scheme.Group();
        g1.setId("g1");
        g1.setGrpkey("g1");
        g1.setName("评价组");
        g1.setGrouptype("2");
        g1.setParentId("g_root");
        g1.setWeight(new BigDecimal("100"));
        g1.setChildaggr("weighted_sum");
        snap.setGroups(List.of(root, g1));

        Scheme.Unit u1 = new Scheme.Unit();
        u1.setId("u1");
        u1.setGroupId("g1");
        u1.setUnitkey("uk1");
        u1.setName("同事互评");
        u1.setSortcode(1);
        u1.setWeight(new BigDecimal("100"));
        u1.setUnitaggr("avg");
        u1.setItemagg("weighted_sum");
        u1.setMinrater(3);
        u1.setRatablejson("{\"gi1\":{\"values\":[\"score\"]}}");
        u1.setShowUnits(List.of("uk2"));
        u1.setShowValues(Map.of("gi1", Set.of("score")));
        u1.setShowRowLock(true);
        u1.setEvaltype("6");
        u1.setEvalref("{\"raterGroupId\":\"rg1\",\"name\":\"同事互评组\"}");
        u1.setFailsafe("1");
        u1.setAnonymous("1");
        Scheme.Unit u2 = new Scheme.Unit();
        u2.setId("u2");
        u2.setGroupId("g1");
        u2.setUnitkey("uk2");
        u2.setName("直属上级");
        u2.setSortcode(2);
        u2.setWeight(new BigDecimal("100"));
        u2.setUnitaggr("avg");
        u2.setItemagg("weighted_sum");
        u2.setShowValues(Map.of());
        u2.setShowRowLock(false);
        u2.setEvaltype("2");
        u2.setFailsafe("3");
        u2.setAnonymous("0");
        snap.setUnits(List.of(u1, u2));

        Scheme.ValueDef score = new Scheme.ValueDef();
        score.setValuekey("score");
        score.setName("评分");
        score.setValuetype("3");
        score.setAssist(false);
        score.setMinval(BigDecimal.ZERO);
        score.setMaxval(new BigDecimal("100"));
        score.setScale(2);
        score.setUnit("分");
        Scheme.ValueDef assist = new Scheme.ValueDef();
        assist.setValuekey("proof");
        assist.setName("佐证");
        assist.setValuetype("1");
        assist.setAssist(true);
        Scheme.ValueDef opt = new Scheme.ValueDef();
        opt.setValuekey("grade");
        opt.setName("等级");
        opt.setValuetype("11");
        Scheme.OptionDef option = new Scheme.OptionDef();
        option.setLabel("A");
        option.setValue("A");
        option.setScore(new BigDecimal("100"));
        opt.setOptions(List.of(option));
        Scheme.Gitem gi1 = new Scheme.Gitem();
        gi1.setId("gi1");
        gi1.setGroupId("g1");
        gi1.setIndid("ind1");
        gi1.setIndkey("i1");
        gi1.setIndname("指标一");
        gi1.setSortcode(1);
        gi1.setWeight(new BigDecimal("60"));
        gi1.setDynamicadd("1");
        gi1.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\",\"tpl\":\"{row.score}\"}");
        gi1.setVeto("1");
        gi1.setVetojson("{\"trigger\":{\"type\":\"number\",\"valueKey\":\"score\",\"min\":0,\"max\":60}}");
        gi1.setValues(List.of(score, assist, opt));
        Scheme.Indicator ind1 = new Scheme.Indicator();
        ind1.setIndid("ind1");
        ind1.setIndkey("i1");
        ind1.setScoreformula("{grp.unit.item.i1.score}");
        gi1.setIndicator(ind1);

        Scheme.Gitem gi2 = new Scheme.Gitem();
        gi2.setId("gi2");
        gi2.setGroupId("g1");
        gi2.setIndid("ind2");
        gi2.setIndkey("i2");
        gi2.setIndname("指标二");
        gi2.setSortcode(2);
        gi2.setWeight(new BigDecimal("40"));
        gi2.setDynamicadd("0");
        Scheme.ValueDef v2 = new Scheme.ValueDef();
        v2.setValuekey("v2");
        v2.setName("分值");
        v2.setValuetype("3");
        v2.setAssist(false);
        gi2.setValues(List.of(v2));
        Scheme.Indicator ind2 = new Scheme.Indicator();
        ind2.setIndid("ind2");
        ind2.setIndkey("i2");
        gi2.setIndicator(ind2);
        snap.setGitems(List.of(gi1, gi2));

        Scheme.RefLine ref = new Scheme.RefLine();
        ref.setGroupId("g1");
        ref.setProkey("hc-pro");
        ref.setInstaggr("last");
        ref.setMissingpolicy("zero");
        ref.setWeight(BigDecimal.ONE);
        snap.setRefs(List.of(ref));

        Scheme.ParamDef pd = new Scheme.ParamDef();
        pd.setKey("hc");
        pd.setMissingpolicy("zero");
        pd.setInstaggr("avg");
        snap.setParamDefs(List.of(pd));
        return snap;
    }

    /*--------------------------------- 活配置实体（B 路输入） ---------------------------------*/

    private PerfProject projectEntity() {
        PerfProject p = new PerfProject();
        p.setId(PROJECT);
        p.setProkey("demo");
        p.setNograde("1");
        p.setGradejson("gjson");
        p.setState("1");
        return p;
    }

    private PerfProject refProjectEntity() {
        PerfProject p = new PerfProject();
        p.setId(REF_PROJECT);
        p.setProkey("hc-pro");
        p.setState("1");
        return p;
    }

    private PerfGroup rootEntity() {
        PerfGroup g = new PerfGroup();
        g.setId("g_root");
        g.setGrpkey("g001");
        g.setName("总分");
        g.setGrouptype("1");
        g.setParentid("NONE");
        g.setWeight(new BigDecimal("100"));
        g.setMaxscore(new BigDecimal("100"));
        g.setMinscore(BigDecimal.ZERO);
        g.setCapplus(new BigDecimal("10"));
        g.setCapminus(new BigDecimal("5"));
        g.setChildaggr("weighted_sum");
        g.setRefgroups("[\"rg1\"]");
        return g;
    }

    private PerfGroup evalGroupEntity() {
        PerfGroup g = new PerfGroup();
        g.setId("g1");
        g.setGrpkey("g1");
        g.setName("评价组");
        g.setGrouptype("2");
        g.setParentid("g_root");
        g.setWeight(new BigDecimal("100"));
        g.setChildaggr("weighted_sum");
        g.setParamjson("[{\"key\":\"hc\",\"missingpolicy\":\"zero\",\"instaggr\":\"avg\"}]");
        return g;
    }

    private PerfEunit unit6Entity() {
        PerfEunit u = new PerfEunit();
        u.setId("u1");
        u.setProjectid(PROJECT);
        u.setGroupid("g1");
        u.setUnitkey("uk1");
        u.setName("同事互评");
        u.setSortcode(1);
        u.setWeight(new BigDecimal("100"));
        u.setUnitaggr("avg");
        u.setItemagg("weighted_sum");
        u.setRatablejson("{\"gi1\":{\"values\":[\"score\"]}}");
        u.setShowunits("[\"uk2\"]");
        u.setShowvaluejson("{\"gi1\":{\"values\":[\"score\"]}}");
        u.setShowrowlock("1");
        u.setEvaltype("6");
        u.setEvalref("{\"raterGroupId\":\"rg1\",\"name\":\"同事互评组\"}");
        u.setFailsafe("1");
        u.setAnonymous("1");
        return u;
    }

    private PerfEunit unit2Entity() {
        PerfEunit u = new PerfEunit();
        u.setId("u2");
        u.setProjectid(PROJECT);
        u.setGroupid("g1");
        u.setUnitkey("uk2");
        u.setName("直属上级");
        u.setSortcode(2);
        u.setWeight(new BigDecimal("100"));
        u.setUnitaggr("avg");
        u.setItemagg("weighted_sum");
        u.setShowrowlock("0");
        u.setEvaltype("2");
        u.setFailsafe("3");
        u.setAnonymous("0");
        return u;
    }

    private PerfRaterGroup raterGroupEntity() {
        PerfRaterGroup rg = new PerfRaterGroup();
        rg.setId("rg1");
        rg.setProjectid(PROJECT);
        rg.setMinrater(3);
        return rg;
    }

    private PerfGitem dynamicGitemEntity() {
        PerfGitem g = new PerfGitem();
        g.setId("gi1");
        g.setProjectid(PROJECT);
        g.setGroupid("g1");
        g.setIndid("ind1");
        g.setSortcode(1);
        g.setWeight(new BigDecimal("60"));
        g.setDynamicadd("1");
        g.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\",\"tpl\":\"{row.score}\"}");
        g.setVeto("1");
        g.setVetojson("{\"trigger\":{\"type\":\"number\",\"valueKey\":\"score\",\"min\":0,\"max\":60}}");
        return g;
    }

    private PerfGitem staticGitemEntity() {
        PerfGitem g = new PerfGitem();
        g.setId("gi2");
        g.setProjectid(PROJECT);
        g.setGroupid("g1");
        g.setIndid("ind2");
        g.setSortcode(2);
        g.setWeight(new BigDecimal("40"));
        g.setDynamicadd("0");
        return g;
    }

    private PerfIndicator indicator1() {
        PerfIndicator i = new PerfIndicator();
        i.setId("ind1");
        i.setIndkey("i1");
        i.setName("指标一");
        i.setScoreformula("{grp.unit.item.i1.score}");
        return i;
    }

    private PerfIndicator indicator2() {
        PerfIndicator i = new PerfIndicator();
        i.setId("ind2");
        i.setIndkey("i2");
        i.setName("指标二");
        return i;
    }

    private PerfIvalue scoreValue() {
        PerfIvalue v = new PerfIvalue();
        v.setIndid("ind1");
        v.setValuekey("score");
        v.setName("评分");
        v.setValuetype("3");
        v.setIsassist("0");
        v.setMinval(BigDecimal.ZERO);
        v.setMaxval(new BigDecimal("100"));
        v.setScale(2);
        v.setUnit("分");
        v.setSortcode(1);
        return v;
    }

    private PerfIvalue assistValue() {
        PerfIvalue v = new PerfIvalue();
        v.setIndid("ind1");
        v.setValuekey("proof");
        v.setName("佐证");
        v.setValuetype("1");
        v.setIsassist("1");
        v.setSortcode(2);
        return v;
    }

    private PerfIvalue optionValue() {
        PerfIvalue v = new PerfIvalue();
        v.setIndid("ind1");
        v.setValuekey("grade");
        v.setName("等级");
        v.setValuetype("11");
        v.setIsassist("0");
        v.setOptions("[{\"label\":\"A\",\"value\":\"A\",\"score\":100}]");
        v.setSortcode(3);
        return v;
    }

    private PerfIvalue v2Value() {
        PerfIvalue v = new PerfIvalue();
        v.setIndid("ind2");
        v.setValuekey("v2");
        v.setName("分值");
        v.setValuetype("3");
        v.setIsassist("0");
        v.setSortcode(1);
        return v;
    }

    private PerfGroupRefproject refLineEntity() {
        PerfGroupRefproject r = new PerfGroupRefproject();
        r.setGroupid("g1");
        r.setRefprojectid(REF_PROJECT);
        r.setInstaggr("last");
        r.setMissingpolicy("zero");
        r.setWeight(BigDecimal.ONE);
        return r;
    }
}
