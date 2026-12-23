package org.farm2.perf.service;

import org.farm2.perf.dao.PerfTdataDao;
import org.farm2.perf.dao.PerfTdataGroupDao;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.impl.PerfTryGradeServiceImpl;
import org.farm2.perf.service.impl.SchemeSnapshotLoader;
import org.farm2.perf.service.impl.TdataTryAssembly;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.luser.dao.LocalOrgDao;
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
 * PerfTryGradeServiceImpl 装配链测试（P3-F6b，详设 §2.3/§11）：mock 快照装载器供手工
 * Scheme，gradeOverride 草稿树直传（绕项目 DAO），真跑 算分+定档；本刀聚焦——
 * 段视图（key/中文名/R0/入档/名额台账）聚合正确、逐人 timeline 出数、quotaRows 已从
 * 每人视图上收到段视图。引擎边界（并列/末位/资格/分段双跑）在 PerfGradeEngineTest 覆盖。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfTryGradeServiceImplTest {

    @Mock
    private PerfTdataDao perfTdataDao;
    @Mock
    private PerfTdataGroupDao perfTdataGroupDao;
    @Mock
    private SchemeSnapshotLoader schemeSnapshotLoader;
    @Mock
    private LocalOrgDao localOrgDao;
    @Mock
    private HrPositionServiceInter hrPositionService;
    @Spy
    private TdataTryAssembly assembly = new TdataTryAssembly();

    @InjectMocks
    private PerfTryGradeServiceImpl service;

    private Scheme scheme;
    private PerfTdata set;

    @BeforeEach
    void setUp() {
        scheme = buildScheme();
        set = new PerfTdata();
        set.setId("t1");
        set.setProjectid("p1");
        set.setState("1");
        set.setSetname("默认");
        when(perfTdataDao.findById("t1")).thenReturn(set);
        when(schemeSnapshotLoader.load(eq("p1"), any())).thenReturn(scheme);
        when(schemeSnapshotLoader.buildUniverse(any())).thenReturn(Map.of());
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    /** 根组 g001(weighted_sum) → 评价组 ge(weight=100, weighted_sum) + 单元 u1(avg) + 单指标 100*/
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
        ge.setName("测评");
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

        Scheme.Gitem g1 = new Scheme.Gitem();
        g1.setId("i1");
        g1.setGroupId("ge");
        g1.setIndkey("score");
        g1.setIndname("分值");
        g1.setWeight(new BigDecimal("100"));
        g1.setDynamicadd("0");
        Scheme.Indicator ind = new Scheme.Indicator();
        ind.setIndid("ind_i1");
        ind.setIndkey("score");
        g1.setIndicator(ind);
        Scheme.ValueDef v = new Scheme.ValueDef();
        v.setValuekey("score");
        v.setName("分值");
        v.setValuetype("3");
        v.setScale(2);
        g1.setValues(List.of(v));

        s.setGroups(new ArrayList<>(List.of(root, ge)));
        s.setUnits(new ArrayList<>(List.of(u1)));
        s.setGitems(new ArrayList<>(List.of(g1)));
        s.setRefs(new ArrayList<>());
        s.setParamDefs(new ArrayList<>());
        s.ensureIndexes();
        return s;
    }

    private void givenPersonsAndTickets(String personJson, String ticketsJson) {
        set.setPersonjson(personJson);
        PerfTdataGroup row = new PerfTdataGroup();
        row.setId("r1");
        row.setTdataid("t1");
        row.setGroupid("ge");
        row.setProjectid("p1");
        row.setDatajson("{\"skippedUnitIds\":[],\"tickets\":" + ticketsJson + "}");
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of(row));
    }

    private String personJson(String... objkeys) {
        StringBuilder sb = new StringBuilder("{\"persons\":[");
        for (int i = 0; i < objkeys.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"objkey\":\"").append(objkeys[i]).append("\"}");
        }
        return sb.append("]}").toString();
    }

    /** 每人一票单指标 score=分（同单元不同评价人，避票查重）*/
    private String tickets(Object... kv) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < kv.length; i += 2) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"objkey\":\"").append(kv[i]).append("\",\"groupId\":\"ge\",\"unitId\":\"u1\",")
              .append("\"raterKey\":\"r").append(i).append("\",\"items\":[")
              .append("{\"gitemId\":\"i1\",\"indkey\":\"score\",")
              .append("\"rows\":[{\"dynId\":\"NONE\",\"values\":{\"score\":").append(kv[i + 1]).append("}}]}]}");
        }
        return sb.append(']').toString();
    }

    /** 分数线三档：A[90,∞) / B[60,90) / D(-∞,60)*/
    private static final String SCORE_TREE = "{\"grades\":["
            + "{\"key\":\"A\",\"name\":\"优秀\",\"sort\":1},"
            + "{\"key\":\"B\",\"name\":\"合格\",\"sort\":2},"
            + "{\"key\":\"D\",\"name\":\"待改进\",\"sort\":3}],\"distScope\":\"1\",\"gradeTree\":["
            + "{\"type\":\"score\",\"children\":["
            + "{\"range\":[90,null],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"A\"}},"
            + "{\"range\":[60,90],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"B\"}},"
            + "{\"range\":[null,60],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}}]}]}";

    /** 排序树：比例 50%→A，兜底→B*/
    private static final String RANK_TREE = "{\"grades\":["
            + "{\"key\":\"A\",\"name\":\"优秀\",\"sort\":1},"
            + "{\"key\":\"B\",\"name\":\"合格\",\"sort\":2}],\"distScope\":\"1\",\"gradeTree\":["
            + "{\"type\":\"rank\",\"quotaBase\":\"roster\",\"children\":["
            + "{\"slot\":{\"type\":\"ratio\",\"maxRatio\":0.5},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"A\"}},"
            + "{\"slot\":{\"type\":\"rest\"},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"B\"}}]}]}";

    /*--------------------------------- 段视图（F6b） ---------------------------------*/

    @Test
    @SuppressWarnings("unchecked")
    void scoreTreeEmitsAllSegmentViewWithNameRosterEntered() {
        givenPersonsAndTickets(personJson("甲高分", "乙中分", "丙低分"),
                tickets("甲高分", 95, "乙中分", 85, "丙低分", 50));

        Map<String, Object> resp = service.trygrade("p1", "t1", SCORE_TREE, false);

        List<Map<String, Object>> segs = (List<Map<String, Object>>) resp.get("segments");
        assertEquals(1, segs.size(), "全体分布=实际一段");
        Map<String, Object> seg = segs.get(0);
        assertEquals("ALL", seg.get("key"));
        assertEquals("全体", seg.get("name"));
        assertEquals(3, ((Number) seg.get("rosterSize")).intValue(), "R0=3");
        assertEquals(3, ((Number) seg.get("entered")).intValue(), "分数线承接全部 3 人");
        assertTrue(((List<EngineOutput.QuotaRow>) seg.get("quotaRows")).isEmpty(),
                "纯分数线方案无名额台账行");

        List<Map<String, Object>> persons = (List<Map<String, Object>>) resp.get("persons");
        Map<String, Object> jia = persons.stream()
                .filter(p -> "甲高分".equals(p.get("objkey"))).findFirst().orElseThrow();
        assertEquals("A", jia.get("finalGrade"));
        assertFalse(jia.containsKey("quotaRows"), "F6b：名额台账已从逐人视图上收到段视图");
        List<EngineOutput.TimelineStep> timeline = (List<EngineOutput.TimelineStep>) jia.get("timeline");
        assertEquals(1, timeline.size());
        assertEquals("ENTER", timeline.get(0).getAction());
        assertEquals("A", timeline.get(0).getToGrade());
    }

    @Test
    @SuppressWarnings("unchecked")
    void rankTreeEmitsQuotaRowAndPerPersonTimeline() {
        givenPersonsAndTickets(personJson("p1", "p2", "p3", "p4"),
                tickets("p1", 100, "p2", 90, "p3", 80, "p4", 70));

        Map<String, Object> resp = service.trygrade("p1", "t1", RANK_TREE, false);

        List<Map<String, Object>> segs = (List<Map<String, Object>>) resp.get("segments");
        assertEquals(4, ((Number) segs.get(0).get("rosterSize")).intValue());
        assertEquals(4, ((Number) segs.get(0).get("entered")).intValue());
        List<EngineOutput.QuotaRow> rows =
                (List<EngineOutput.QuotaRow>) segs.get(0).get("quotaRows");
        //R43：rest 兜底也出账（段台账按档列全）
        assertEquals(2, rows.size());
        EngineOutput.QuotaRow row = rows.get(0);
        assertEquals("ratio", row.getSlotType());
        assertEquals("A", row.getGradeKey());
        assertEquals("roster", row.getQuotaBase());
        assertEquals(2, row.getQuota(), "4×50% HALF_UP=2");
        assertEquals(2, row.getActual());
        assertFalse(row.isTiedOverflow());
        EngineOutput.QuotaRow restRow = rows.get(1);
        assertEquals("rest", restRow.getSlotType());
        assertEquals("B", restRow.getGradeKey());
        assertNull(restRow.getQuota(), "兜底名额无上限");
        assertEquals(2, restRow.getActual(), "未入 A 的两人由兜底承接");

        List<Map<String, Object>> persons = (List<Map<String, Object>>) resp.get("persons");
        Map<String, Object> first = persons.stream()
                .filter(p -> "p1".equals(p.get("objkey"))).findFirst().orElseThrow();
        List<EngineOutput.TimelineStep> tl = (List<EngineOutput.TimelineStep>) first.get("timeline");
        assertEquals(List.of("RATIO_KEEP", "ENTER"),
                tl.stream().map(EngineOutput.TimelineStep::getAction).toList(),
                "榜首：比例入选→定档 A");
        Map<String, Object> third = persons.stream()
                .filter(p -> "p3".equals(p.get("objkey"))).findFirst().orElseThrow();
        List<EngineOutput.TimelineStep> tl3 = (List<EngineOutput.TimelineStep>) third.get("timeline");
        assertEquals(List.of("RATIO_PRESS", "ENTER"),
                tl3.stream().map(EngineOutput.TimelineStep::getAction).toList(),
                "第三名：名额满压入兜底名额→定档 B");
        assertEquals("B", third.get("finalGrade"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void personalParamsDriveScoreAndGradeWithoutCrossPersonOverwrite() {
        Scheme.ParamDef def = new Scheme.ParamDef();
        def.setKey("last");
        def.setMissingpolicy("zero");
        scheme.getParamDefs().add(def);
        Scheme.Group root = scheme.getGroups().get(0);
        root.setChildaggr("formula");
        root.setFormula("{grp.ge.total} + {param.last}");
        String people = "{\"persons\":["
                + "{\"objkey\":\"张三\",\"paramValues\":{\"last\":80}},"
                + "{\"objkey\":\"李四\",\"paramValues\":{\"last\":90}}]}";
        givenPersonsAndTickets(people, tickets("张三", 10, "李四", 10));
        String conditionTree = "{\"grades\":["
                + "{\"key\":\"A\",\"name\":\"优秀\",\"sort\":1},"
                + "{\"key\":\"B\",\"name\":\"合格\",\"sort\":2}],\"distScope\":\"1\",\"gradeTree\":["
                + "{\"type\":\"condition\",\"children\":["
                + "{\"expr\":\"{param.last} >= 85\",\"node\":{\"type\":\"leaf\",\"gradeKey\":\"A\"}},"
                + "{\"expr\":\"1 == 1\",\"node\":{\"type\":\"leaf\",\"gradeKey\":\"B\"}}]}]}";

        Map<String, Object> resp = service.trygrade("p1", "t1", conditionTree, false);
        List<Map<String, Object>> persons = (List<Map<String, Object>>) resp.get("persons");
        Map<String, Object> zhang = persons.stream()
                .filter(p -> "张三".equals(p.get("objkey"))).findFirst().orElseThrow();
        Map<String, Object> li = persons.stream()
                .filter(p -> "李四".equals(p.get("objkey"))).findFirst().orElseThrow();

        assertEquals(0, new BigDecimal("90").compareTo((BigDecimal) zhang.get("totalScore")));
        assertEquals(0, new BigDecimal("100").compareTo((BigDecimal) li.get("totalScore")));
        assertEquals("B", zhang.get("finalGrade"));
        assertEquals("A", li.get("finalGrade"));
    }
}
