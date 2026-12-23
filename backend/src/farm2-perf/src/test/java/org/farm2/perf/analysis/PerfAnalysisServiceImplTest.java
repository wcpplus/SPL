package org.farm2.perf.analysis;

import com.alibaba.fastjson2.JSON;
import org.farm2.perf.analysis.controller.PerfAnalysisController;
import org.farm2.perf.analysis.dao.PerfAnalysisMapper;
import org.farm2.perf.analysis.dto.PerfAnalysisAdjustment;
import org.farm2.perf.analysis.dto.PerfAnalysisDistribution;
import org.farm2.perf.analysis.dto.PerfAnalysisDrillQuery;
import org.farm2.perf.analysis.dto.PerfAnalysisDrillResult;
import org.farm2.perf.analysis.dto.PerfAnalysisOverview;
import org.farm2.perf.analysis.dto.PerfAnalysisQueryRows;
import org.farm2.perf.analysis.dto.PerfAnalysisTrend;
import org.farm2.perf.analysis.dto.PerfPersonHistoryView;
import org.farm2.perf.analysis.service.impl.PerfAnalysisServiceImpl;
import org.farm2.perf.analysis.utils.PerfAnalysisNumbers;
import org.farm2.perf.analysis.utils.PerfAnalysisSegmentNames;
import org.farm2.perf.engine.model.grade.GradeEnvelope;
import org.farm2.perf.service.impl.GradeTreeParser;
import org.farm2.perf.service.impl.PerfHistoryAssembler;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.service.impl.ConfSnapshotParser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.prepost.PreAuthorize;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PerfAnalysisServiceImplTest {
    private static final String CYCLE = "CYCLE-CURRENT";
    private static final String PROJECT = "PROJECT-1";
    private static final String GRADES = """
            {"distScope":"2","segmentOrgs":[
              {"id":"ORG-X","name":"研发"},{"id":"ORG-Y","name":"第二分组"}
            ],"grades":[
              {"key":"B","name":"良好","sort":2},
              {"key":"A","name":"优秀","sort":1},
              {"key":"NONE","name":"自定义NONE档","sort":3}
            ]}
            """;
    @Mock
    private PerfCycleDao cycleDao;
    @Mock
    private PerfAnalysisMapper analysisMapper;
    @Mock
    private PerfSheetMapper sheetMapper;
    @Mock
    private PerfSheetDao sheetDao;
    private PerfAnalysisServiceImpl service;

    @BeforeEach
    void setUp() {
        ConfSnapshotParser parser = new ConfSnapshotParser();
        //历史装配走真实组件（快照解析为真实 parser，cycleDao/sheetMapper 为 mock），覆盖组装全链路
        PerfHistoryAssembler historyAssembler = new PerfHistoryAssembler(cycleDao, parser);
        service = new PerfAnalysisServiceImpl(cycleDao, analysisMapper, parser,
                sheetMapper, historyAssembler, sheetDao);
    }

    @Test
    void overviewUsesPreviousPublishedCycleAndFrozenGradeSort() {
        PerfAnalysisQueryRows.CycleAggregate previous = cycleAggregate(
                "CYCLE-PREV", 2, 2, 0, new BigDecimal("161"));
        PerfAnalysisQueryRows.CycleAggregate current = cycleAggregate(
                CYCLE, 4, 2, 1, new BigDecimal("170"));
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        when(analysisMapper.aggregatePublishedCycles(PROJECT)).thenReturn(List.of(previous, current));
        when(analysisMapper.aggregateAdjustmentFacts(CYCLE)).thenReturn(List.of(
                fact("A", "NONE", "NONE", 1), fact("NONE", "A", "A", 1), fact(null, "A", "A", 1)));

        PerfAnalysisOverview result = service.overview(CYCLE);

        assertEquals(4, result.getParticipantCount());
        assertEquals(new BigDecimal("85.0000"), result.getAverageScore());
        assertEquals(new BigDecimal("80.5000"), result.getPreviousAverageScore());
        assertEquals(new BigDecimal("4.5000"), result.getAverageScoreDelta());
        assertEquals(2L, result.getParticipantDelta());
        assertEquals(3L, result.getChangeCount());
        assertEquals(1L, result.getUpCount(), "A(sort=1) ← NONE(sort=3) 为上调");
        assertEquals(1L, result.getDownCount());
        assertEquals(1L, result.getEnterGradeCount(), "真实 NONE 等次 key 不得当作未定档");
        assertEquals(0L, result.getExitGradeCount());
        assertEquals(0L, result.getUnchangedCount());
    }

    @Test
    void noGradeKeepsGradeAndCalibrationValuesNull() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(true, ""));
        when(analysisMapper.aggregatePublishedCycles(PROJECT)).thenReturn(List.of(
                cycleAggregate(CYCLE, 2, 0, 1, null)));

        PerfAnalysisOverview result = service.overview(CYCLE);

        assertNull(result.getGradedCount());
        assertNull(result.getAverageScore());
        assertNull(result.getChangeCount());
        assertNull(result.getUpCount());
        verify(analysisMapper, never()).aggregateAdjustmentFacts(any());
    }

    @Test
    void distributionSortsGradesAndSeparatesSpecialUngradedAndZeroDenominator() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        when(analysisMapper.countFormalStatus(CYCLE)).thenReturn(formalStatus(7, 2));
        when(analysisMapper.aggregateDistribution(CYCLE)).thenReturn(List.of(
                distribution("ORG-X", "A", 2, 2, 0),
                distribution("ORG-X", null, 2, 0, 1),
                distribution("ORG-Y", null, 1, 0, 1)));

        PerfAnalysisDistribution result = service.distribution(CYCLE, null);

        assertEquals(List.of("A", "B", "NONE"), result.getGrades().stream()
                .map(PerfAnalysisDistribution.GradeItem::getKey).toList());
        PerfAnalysisDistribution.Row x = result.getRows().stream()
                .filter(row -> "ORG-X".equals(row.getSegmentKey())).findFirst().orElseThrow();
        assertEquals(4, x.getParticipantCount());
        assertEquals(2, x.getGradedCount());
        assertEquals(1, x.getUngradedCount());
        assertEquals("研发", x.getSegmentName());
        assertEquals(2, result.getSpecialCount());
        assertEquals(2, result.getUngroupedCount(), "正常正式参与但未进入分组计算者必须全场单列");
        assertEquals(new BigDecimal("100.0000"), x.getCells().get(0).getPercentage());
        PerfAnalysisDistribution.Row y = result.getRows().stream()
                .filter(row -> "ORG-Y".equals(row.getSegmentKey())).findFirst().orElseThrow();
        assertNull(y.getCells().get(0).getPercentage(), "分母为零不能伪装成正常 0%");
    }

    @Test
    void distributionSegmentFilterKeepsFullSegmentOptions() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        when(analysisMapper.countFormalStatus(CYCLE)).thenReturn(formalStatus(3, 0));
        when(analysisMapper.aggregateDistribution(CYCLE)).thenReturn(List.of(
                distribution("ORG-X", "A", 2, 2, 0),
                distribution("ORG-Y", "B", 1, 1, 0)));

        PerfAnalysisDistribution result = service.distribution(CYCLE, "ORG-X");

        assertEquals(1, result.getRows().size());
        assertEquals(2, result.getSegments().size(), "筛选一个段不能把全量段选项收缩掉");
        assertEquals(2, result.getTotals().getParticipantCount());
        assertThrows(RuntimeException.class, () -> service.distribution(CYCLE, "MISSING"));
    }

    @Test
    void distributionRejectsUnknownFrozenGradeInsteadOfDroppingIt() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        when(analysisMapper.countFormalStatus(CYCLE)).thenReturn(formalStatus(1, 0));
        when(analysisMapper.aggregateDistribution(CYCLE)).thenReturn(List.of(
                distribution("ORG-X", "UNKNOWN", 1, 1, 0)));
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.distribution(CYCLE, null));
        assertTrue(error.getMessage().contains("冻结等次字典之外"));
    }

    @Test
    void drillReturnsOnlyPersonResultAndSegmentRankFields() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        when(analysisMapper.countDistributionPeople(CYCLE, null, List.of("A"))).thenReturn(1L);
        PerfAnalysisQueryRows.PersonRow row = new PerfAnalysisQueryRows.PersonRow();
        row.setSheetId("SHEET-1");
        row.setName("张三");
        row.setOrgId("ORG-1");
        row.setOrgName("研发部");
        row.setPostId("POST-1");
        row.setPostName("工程师");
        row.setTotalScore(new BigDecimal("91.2345"));
        row.setGrade("A");
        row.setRankNo(2);
        row.setRosterSize(5);
        row.setSegmentKey("ORG-X");
        row.setExemptType("0");
        when(analysisMapper.queryDistributionPeople(CYCLE, null, List.of("A"), 20, 0L))
                .thenReturn(List.of(row));
        PerfAnalysisDrillQuery query = new PerfAnalysisDrillQuery();
        query.setDrillType("DISTRIBUTION");
        query.setGradeKeys(List.of("A"));

        PerfAnalysisDrillResult result = service.queryDrill(CYCLE, query);

        assertEquals(1, result.getTotal());
        assertEquals(1, result.getPage());
        assertEquals(20, result.getPageSize());
        assertEquals("优秀", result.getRecords().get(0).getGradeName());
        assertEquals("研发", result.getRecords().get(0).getSegmentName());
        assertEquals(2, result.getRecords().get(0).getRankNo());
        assertEquals(5, result.getRecords().get(0).getRosterSize());
    }

    @Test
    void adjustmentReturnsThreeIndependentViewsOnTheSamePopulation() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        when(analysisMapper.countFormalStatus(CYCLE)).thenReturn(formalStatus(2, 1));
        when(analysisMapper.aggregateAdjustmentFacts(CYCLE)).thenReturn(List.of(
                fact("B", "A", "A", 1),
                fact("A", "B", "A", 1)));

        PerfAnalysisAdjustment result = service.adjustment(CYCLE);

        assertEquals(2, result.getParticipantCount());
        assertEquals(1, result.getSpecialCount());
        assertEquals(1, result.getFull().getUpCount());
        assertEquals(1, result.getFull().getUnchangedCount());
        assertEquals(1, result.getCalibration().getUpCount());
        assertEquals(1, result.getCalibration().getDownCount());
        assertEquals(1, result.getAppeal().getUpCount());
        assertEquals(1, result.getAppeal().getUnchangedCount());
    }

    @Test
    void adjustmentRejectsMissingBaselinePopulation() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        when(analysisMapper.countFormalStatus(CYCLE)).thenReturn(formalStatus(2, 0));
        when(analysisMapper.aggregateAdjustmentFacts(CYCLE)).thenReturn(List.of(fact("A", "A", "A", 1)));
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.adjustment(CYCLE));
        assertTrue(error.getMessage().contains("基线人数不一致"));
    }

    @Test
    void adjustmentDrillReturnsBaselineCalibrationAndFinalPaths() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        when(analysisMapper.countAdjustmentPeople(eq(CYCLE), eq("FULL"), any())).thenReturn(1L);
        PerfAnalysisQueryRows.PersonRow row = new PerfAnalysisQueryRows.PersonRow();
        row.setSheetId("SHEET-1");
        row.setName("张三");
        row.setOrgId("ORG-X");
        row.setOrgName("研发");
        row.setPostId("POST-1");
        row.setPostName("工程师");
        row.setTotalScore(new BigDecimal("90"));
        row.setGrade("A");
        row.setRankNo(1);
        row.setRosterSize(8);
        row.setSegmentKey("ORG-X");
        row.setExemptType("0");
        row.setBaselineTotalScore(new BigDecimal("80"));
        row.setBaselineGrade("B");
        row.setBaselineRankNo(3);
        row.setBaselineRosterSize(10);
        row.setBaselineSegmentKey("ORG-Y");
        row.setCalibrationTotalScore(new BigDecimal("85"));
        row.setCalibrationGrade("NONE");
        row.setCalibrationRankNo(2);
        row.setCalibrationRosterSize(9);
        row.setCalibrationSegmentKey("ORG-X");
        row.setCalibrationImpactType(2);
        row.setAppealImpactType(1);
        when(analysisMapper.queryAdjustmentPeople(eq(CYCLE), eq("FULL"), any(), eq(20), eq(0L)))
                .thenReturn(List.of(row));
        PerfAnalysisDrillQuery query = new PerfAnalysisDrillQuery();
        query.setDrillType("CALIBRATION");
        query.setScope("FULL");
        query.setDirection("UP");

        PerfAnalysisDrillResult result = service.queryDrill(CYCLE, query);

        assertEquals(1, result.getTotal());
        var person = result.getRecords().get(0);
        assertEquals("B", person.getBaseline().getGrade());
        assertEquals(10, person.getBaseline().getRosterSize());
        assertEquals("第二分组", person.getBaseline().getSegmentName());
        assertEquals("自定义NONE档", person.getAfterCalibration().getGradeName());
        assertEquals("A", person.getFinalResult().getGrade());
        assertEquals("UP", person.getAdjustmentDirection());
        assertEquals(2, person.getCalibrationImpactType());
        assertEquals(1, person.getAppealImpactType());
    }

    @Test
    void adjustmentDrillRejectsInvalidScopeAndIncompletePair() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        PerfAnalysisDrillQuery query = new PerfAnalysisDrillQuery();
        query.setDrillType("CALIBRATION");
        query.setScope("BAD");
        assertThrows(RuntimeException.class, () -> service.queryDrill(CYCLE, query));
        query.setScope("FULL");
        query.setFromGrade("A");
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.queryDrill(CYCLE, query));
        assertTrue(error.getMessage().contains("同时提供起点和终点"));
        verify(analysisMapper, never()).countAdjustmentPeople(any(), any(), any());
    }

    @Test
    void trendUsesSharedHistoryAndReturnsFrozenStructures() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        when(analysisMapper.aggregatePublishedCycles(PROJECT)).thenReturn(List.of(
                cycleAggregate("PREV", 2, 2, 0, new BigDecimal("160")),
                cycleAggregate(CYCLE, 4, 2, 1, new BigDecimal("170"))));
        when(analysisMapper.aggregatePublishedGradeCounts(PROJECT)).thenReturn(List.of(
                gradeCount("PREV", "A", 1), gradeCount("PREV", "B", 1), gradeCount(CYCLE, "A", 3)));

        PerfAnalysisTrend result = service.trend(CYCLE);

        assertEquals(PROJECT, result.getProjectId());
        assertTrue(result.isComparable());
        assertEquals(2, result.getCycles().size());
        assertTrue(result.getCycles().get(1).isCurrent());
        assertEquals(new BigDecimal("5.0000"), result.getCycles().get(1).getAverageScoreDelta());
    }

    @Test
    void trendDrillRejectsCrossProjectTarget() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        PerfCycle target = cycle(false, GRADES);
        target.setId("TARGET");
        target.setProjectid("OTHER-PROJECT");
        when(cycleDao.findById("TARGET")).thenReturn(target);
        PerfAnalysisDrillQuery query = new PerfAnalysisDrillQuery();
        query.setDrillType("TREND");
        query.setTargetCycleId("TARGET");

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.queryDrill(CYCLE, query));
        assertTrue(error.getMessage().contains("不属于当前项目"));
        verify(analysisMapper, never()).countTrendPeople(any());
    }

    @Test
    void trendDrillRejectsUnpublishedTarget() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        PerfCycle target = cycle(false, GRADES);
        target.setId("TARGET");
        target.setCstate("6");
        when(cycleDao.findById("TARGET")).thenReturn(target);
        PerfAnalysisDrillQuery query = new PerfAnalysisDrillQuery();
        query.setDrillType("TREND");
        query.setTargetCycleId("TARGET");

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.queryDrill(CYCLE, query));
        assertTrue(error.getMessage().contains("只有已发布周期"));
        verify(analysisMapper, never()).countTrendPeople(any());
    }

    @Test
    void trendDrillAllowsNoGradeProjectAndReturnsSpecialPerson() {
        when(cycleDao.findById(CYCLE)).thenReturn(cycle(true, ""));
        when(analysisMapper.countTrendPeople(CYCLE)).thenReturn(1L);
        PerfAnalysisQueryRows.PersonRow row = new PerfAnalysisQueryRows.PersonRow();
        row.setSheetId("SHEET-SPECIAL");
        row.setName("特殊人员");
        row.setOrgId("ORG-X");
        row.setOrgName("研发");
        row.setExemptType("2");
        when(analysisMapper.queryTrendPeople(CYCLE, 20, 0L)).thenReturn(List.of(row));
        PerfAnalysisDrillQuery query = new PerfAnalysisDrillQuery();
        query.setDrillType("TREND");
        query.setTargetCycleId(CYCLE);

        PerfAnalysisDrillResult result = service.queryDrill(CYCLE, query);

        assertEquals(1, result.getTotal());
        assertEquals("2026 年考核", result.getCycleName());
        assertEquals(CYCLE, result.getCycleId());
        assertTrue(result.getRecords().get(0).isSpecial());
        assertNull(result.getRecords().get(0).getGradeName());
        assertNull(result.getRecords().get(0).getSegmentName());
    }

    @Test
    void drillMissingTypeAndScopeReturnControlledErrors() {
        RuntimeException missingType = assertThrows(RuntimeException.class,
                () -> service.queryDrill(CYCLE, new PerfAnalysisDrillQuery()));
        assertTrue(missingType.getMessage().contains("个人钻取类型只支持"));

        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        PerfAnalysisDrillQuery missingScope = new PerfAnalysisDrillQuery();
        missingScope.setDrillType("CALIBRATION");
        RuntimeException scopeError = assertThrows(RuntimeException.class,
                () -> service.queryDrill(CYCLE, missingScope));
        assertTrue(scopeError.getMessage().contains("结果调整口径只支持"));
        verify(analysisMapper, never()).countAdjustmentPeople(any(), any(), any());
    }

    @Test
    void drillRejectsUnsupportedTypeAndInvalidPaging() {
        PerfAnalysisDrillQuery unsupported = new PerfAnalysisDrillQuery();
        unsupported.setDrillType("OTHER");
        assertThrows(RuntimeException.class, () -> service.queryDrill(CYCLE, unsupported));

        when(cycleDao.findById(CYCLE)).thenReturn(cycle(false, GRADES));
        PerfAnalysisDrillQuery invalid = new PerfAnalysisDrillQuery();
        invalid.setDrillType("DISTRIBUTION");
        invalid.setPageSize(101);
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.queryDrill(CYCLE, invalid));
        assertTrue(error.getMessage().contains("1~100"));
        verify(analysisMapper, never()).countDistributionPeople(any(), any(), any());
    }

    @Test
    void nonTerminatingAverageAndZeroDenominatorAreExplicit() {
        assertEquals(new BigDecimal("33.3333"),
                PerfAnalysisNumbers.average(new BigDecimal("100"), 3));
        assertEquals(new BigDecimal("33.3333"), PerfAnalysisNumbers.percentage(1, 3));
        assertNull(PerfAnalysisNumbers.percentage(0, 0));
        assertNull(PerfAnalysisNumbers.delta(null, new BigDecimal("1.0000")));
    }

    @Test
    void segmentNameUsesFrozenOrgAndHistoricalPostSnapshots() {
        GradeEnvelope envelope = GradeTreeParser.parse("""
                {"distScope":"4","grades":[{"key":"A","name":"优秀","sort":1}],
                 "segmentOrgs":[{"id":"ORG-SEG","name":"冻结分段机构"}]}
                """);
        PerfAnalysisQueryRows.PersonRow person = new PerfAnalysisQueryRows.PersonRow();
        person.setOrgId("ORG-DIRECT");
        person.setOrgName("考核时点直属机构");
        person.setPostId("POST-1");
        person.setPostName("考核时点主岗");
        person.setSegmentKey("ORG-SEG|POST-1");
        assertEquals("冻结分段机构 · 考核时点主岗", PerfAnalysisSegmentNames.resolve(envelope, person));
        person.setSegmentKey("bad-key");
        assertNull(PerfAnalysisSegmentNames.resolve(envelope, person));

        GradeEnvelope directOrg = GradeTreeParser.parse("""
                {"distScope":"2","grades":[{"key":"A","name":"优秀","sort":1}]}
                """);
        person.setSegmentKey("ORG-DIRECT");
        assertEquals("考核时点直属机构", PerfAnalysisSegmentNames.resolve(directOrg, person));

        GradeEnvelope postScope = GradeTreeParser.parse("""
                {"distScope":"3","grades":[{"key":"A","name":"优秀","sort":1}]}
                """);
        person.setSegmentKey("POST-1");
        assertEquals("考核时点主岗", PerfAnalysisSegmentNames.resolve(postScope, person));
        GradeEnvelope allScope = GradeTreeParser.parse("""
                {"distScope":"1","grades":[{"key":"A","name":"优秀","sort":1}]}
                """);
        person.setSegmentKey("ALL");
        assertEquals("全体", PerfAnalysisSegmentNames.resolve(allScope, person));
    }

    @Test
    void controllerEndpointsUseIndependentAnalysisPermission() throws NoSuchMethodException {
        //personHistory 例外：本人零门槛、他人服务层硬闸，故意不加方法级权限注解
        for (String method : List.of("overview", "distribution", "adjustment", "trend", "queryDrill",
                "sheetResult", "sheetHistory")) {
            PreAuthorize permission = java.util.Arrays.stream(PerfAnalysisController.class.getDeclaredMethods())
                    .filter(item -> item.getName().equals(method)).findFirst().orElseThrow()
                    .getAnnotation(PreAuthorize.class);
            assertEquals("@farmAction.has('perfAnalysis.view')", permission.value());
        }
    }

    @Test
    void personHistoryEndpointHasNoMethodLevelPermission() throws NoSuchMethodException {
        //人员历史端点靠服务层"本人/147"条件闸，不能挂方法级注解，否则员工看自己也会被 403
        PreAuthorize permission = java.util.Arrays.stream(PerfAnalysisController.class.getDeclaredMethods())
                .filter(item -> item.getName().equals("personHistory")).findFirst().orElseThrow()
                .getAnnotation(PreAuthorize.class);
        assertNull(permission);
    }

    /*---------------- 人员历次考核（用户详情「绩效考核」tab） ----------------*/

    @Test
    void personHistorySelfAllowedWithoutAnalysisPermission() {
        when(sheetMapper.listMyHistoryScores("me")).thenReturn(List.of(
                personHistoryRow("C1", "2025 年度", PROJECT, "IT项目", "20251231", "B")));
        when(cycleDao.findSnapshotsByIds(any())).thenReturn(List.of(historyCycle("C1")));

        PerfPersonHistoryView view = service.personHistory("me", "me", false);

        assertEquals("张三", view.getTargetName());
        assertEquals(1, view.getGroups().size());
        assertEquals(1, view.getGroups().get(0).getPoints().size());
        //标尺来自该周期冻结字典，按 sort 升序（GRADES 内 B/A/NONE，排序后 A/B/NONE）
        assertEquals(List.of("A", "B", "NONE"),
                view.getGroups().get(0).getGradeScale().stream().map(g -> g.getKey()).toList());
    }

    @Test
    void personHistoryOtherRejectedWithoutPermission() {
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.personHistory("other", "me", false));
        assertTrue(error.getMessage().contains("无权"));
        verify(sheetMapper, never()).listMyHistoryScores(any());
    }

    @Test
    void personHistoryGroupsByProjectAndScaleFollowsLatestCycleInGroup() {
        //P1 两个周期（标尺取末位 C2 的 A/C 字典），P2 一个周期；行已按考核期间全局升序
        String latestGradeJson = """
                {"grades":[{"key":"A","name":"优秀","sort":1},{"key":"C","name":"待改进","sort":2}]}
                """;
        when(sheetMapper.listMyHistoryScores("other")).thenReturn(List.of(
                personHistoryRow("C1", "2025 年度", PROJECT, "IT项目", "20251231", "B"),
                personHistoryRow("C2", "2026 年度", PROJECT, "IT项目", "20261231", "A"),
                personHistoryRow("C3", "销售季度", "PROJECT-2", "销售项目", "20260930", "A")));
        PerfCycle c1 = historyCycle("C1");
        PerfCycle c2 = historyCycle("C2");
        c2.setConfjson(JSON.toJSONString(Map.of("project", Map.of(
                "name", "IT项目", "noGrade", false, "gradeJson", latestGradeJson))));
        PerfCycle c3 = historyCycle("C3");
        when(cycleDao.findSnapshotsByIds(any())).thenReturn(List.of(c1, c2, c3));

        PerfPersonHistoryView view = service.personHistory("other", "hr", true);

        assertEquals(2, view.getGroups().size());
        PerfPersonHistoryView.ProjectGroup first = view.getGroups().get(0);
        assertEquals(PROJECT, first.getProjectId());
        assertEquals("IT项目", first.getProjectName());
        assertEquals(2, first.getPoints().size());
        assertEquals("C1", first.getPoints().get(0).getCycleId());
        //P1 标尺跟组内最新周期 C2：只有 A/C，历史 B 档落标尺外（前端断档）
        assertEquals(List.of("A", "C"),
                first.getGradeScale().stream().map(g -> g.getKey()).toList());
        PerfPersonHistoryView.ProjectGroup second = view.getGroups().get(1);
        assertEquals("PROJECT-2", second.getProjectId());
        assertEquals(1, second.getPoints().size());
        assertEquals("销售项目", second.getProjectName());
    }

    @Test
    void personHistoryBlankTargetRejected() {
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.personHistory("  ", "me", true));
        assertTrue(error.getMessage().contains("登录状态"));
    }

    @Test
    void personHistoryNoRowsReturnsBlankViewWithoutSnapshotLoad() {
        when(sheetMapper.listMyHistoryScores("me")).thenReturn(List.of());

        PerfPersonHistoryView view = service.personHistory("me", "me", false);

        assertTrue(view.getGroups().isEmpty());
        verify(cycleDao, never()).findSnapshotsByIds(any());
    }

    @Test
    void sheetHistoryReturnsOnlyTheProjectGroupOfTheGivenSheet() {
        PerfSheet sheet = new PerfSheet();
        sheet.setId("S-C2");
        sheet.setState("1");
        sheet.setCycleid("C2");
        sheet.setObjkey("other");
        when(sheetDao.findById("S-C2")).thenReturn(sheet);
        PerfCycle current = new PerfCycle();
        current.setId("C2");
        current.setState("1");
        current.setProjectid(PROJECT);
        when(cycleDao.findById("C2")).thenReturn(current);
        //同人员跨两个方案的历史，sheetHistory 只回当前考核表所属方案那一组
        when(sheetMapper.listMyHistoryScores("other")).thenReturn(List.of(
                personHistoryRow("C1", "2025 年度", PROJECT, "IT项目", "20251231", "B"),
                personHistoryRow("C2", "2026 年度", PROJECT, "IT项目", "20261231", "A"),
                personHistoryRow("C3", "销售季度", "PROJECT-2", "销售项目", "20260930", "A")));
        when(cycleDao.findSnapshotsByIds(any())).thenReturn(List.of(historyCycle("C1"), historyCycle("C2"), historyCycle("C3")));

        PerfMineHistoryView view = service.sheetHistory("S-C2");

        assertEquals(2, view.getPoints().size());
        assertEquals(List.of("C1", "C2"),
                view.getPoints().stream().map(p -> p.getCycleId()).toList());
        //标尺为该组最新周期 C2 所在组的组内字典（GRADES 排序后 A/B/NONE）
        assertEquals(List.of("A", "B", "NONE"),
                view.getGradeScale().stream().map(g -> g.getKey()).toList());
    }

    @Test
    void sheetHistoryRejectsBlankAndMissingSheet() {
        RuntimeException blank = assertThrows(RuntimeException.class, () -> service.sheetHistory(" "));
        assertTrue(blank.getMessage().contains("考核表 ID"));
        when(sheetDao.findById("gone")).thenReturn(null);
        RuntimeException missing = assertThrows(RuntimeException.class, () -> service.sheetHistory("gone"));
        assertTrue(missing.getMessage().contains("考核表不存在"));
    }

    private Map<String, Object> personHistoryRow(String cycleId, String cycleName, String projectId,
                                                 String projectName, String endDate, String grade) {
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("CYCLEID", cycleId);
        row.put("CYCLENAME", cycleName);
        row.put("CSTATE", "7");
        row.put("ARCHSTATE", "0");
        row.put("BEGINDATE", "20260101");
        row.put("ENDDATE", endDate);
        row.put("PROJECTID", projectId);
        row.put("PROJECTNAME", projectName);
        row.put("OBJNAME", "张三");
        row.put("SHEETID", "S-" + cycleId);
        row.put("TOTALSCORE", new BigDecimal("88.5000"));
        row.put("GRADE", grade);
        row.put("RANKNO", 2L);
        row.put("EXEMPTTYPE", "0");
        return row;
    }

    private PerfCycle historyCycle(String id) {
        PerfCycle cycle = new PerfCycle();
        cycle.setId(id);
        cycle.setConfjson(JSON.toJSONString(Map.of("project", Map.of(
                "name", "IT项目", "noGrade", false, "gradeJson", GRADES))));
        return cycle;
    }

    private PerfCycle cycle(boolean noGrade, String gradeJson) {
        PerfCycle cycle = new PerfCycle();
        cycle.setId(CYCLE);
        cycle.setProjectid(PROJECT);
        cycle.setName("2026 年考核");
        cycle.setBegindate("20260101");
        cycle.setEnddate("20261231");
        cycle.setPublishtime("20270105120000");
        cycle.setState("1");
        cycle.setCstate("7");
        cycle.setConfjson(JSON.toJSONString(Map.of("project", Map.of(
                "name", "IT项目", "noGrade", noGrade, "gradeJson", gradeJson))));
        return cycle;
    }

    private PerfAnalysisQueryRows.CycleAggregate cycleAggregate(
            String id, long participants, long scores, long special, BigDecimal sum) {
        PerfAnalysisQueryRows.CycleAggregate row = new PerfAnalysisQueryRows.CycleAggregate();
        row.setCycleId(id);
        row.setCycleName(id);
        row.setProjectId(PROJECT);
        row.setBeginDate("20260101");
        row.setNoGradeFlag("false");
        row.setGradeJson(GRADES);
        row.setParticipantCount(participants);
        row.setScoreCount(scores);
        row.setSpecialCount(special);
        row.setScoreSum(sum);
        row.setGradedCount(Math.max(0, participants - special));
        return row;
    }

    private PerfAnalysisQueryRows.AdjustmentFact fact(
            String baseline, String calibration, String finalGrade, long count) {
        PerfAnalysisQueryRows.AdjustmentFact row = new PerfAnalysisQueryRows.AdjustmentFact();
        row.setBaselineGrade(baseline);
        row.setCalibrationGrade(calibration);
        row.setFinalGrade(finalGrade);
        row.setCount(count);
        return row;
    }

    private PerfAnalysisQueryRows.CycleGradeCount gradeCount(String cycleId, String grade, long count) {
        PerfAnalysisQueryRows.CycleGradeCount row = new PerfAnalysisQueryRows.CycleGradeCount();
        row.setCycleId(cycleId);
        row.setGrade(grade);
        row.setCount(count);
        return row;
    }

    private PerfAnalysisQueryRows.DistributionAggregate distribution(
            String segmentKey, String grade, long participants, long graded, long ungraded) {
        PerfAnalysisQueryRows.DistributionAggregate row = new PerfAnalysisQueryRows.DistributionAggregate();
        row.setSegmentKey(segmentKey);
        row.setOrgId(segmentKey);
        row.setOrgName(segmentKey);
        row.setPostId("POST-1");
        row.setPostName("岗位快照");
        row.setGrade(grade);
        row.setParticipantCount(participants);
        row.setGradedCount(graded);
        row.setUngradedCount(ungraded);
        return row;
    }

    private PerfAnalysisQueryRows.FormalStatus formalStatus(long normal, long special) {
        PerfAnalysisQueryRows.FormalStatus status = new PerfAnalysisQueryRows.FormalStatus();
        status.setNormalCount(normal);
        status.setSpecialCount(special);
        return status;
    }
}
