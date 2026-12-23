package org.farm2.perf.service.impl;

import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfKeyeventMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSharedScoreDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfFormalResultBatch;
import org.farm2.perf.dto.cycle.PerfResultExternalFacts;
import org.farm2.perf.engine.grade.RosterGradeContext;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfFormalResultCalculatorTest {

    @Mock PerfSheetDao sheetDao;
    @Mock PerfScoreMapper scoreMapper;
    @Mock PerfEtaskMapper etaskMapper;
    @Mock PerfResolveFailMapper resolveFailMapper;
    @Mock PerfKeyeventMapper keyeventMapper;
    @Mock HrEmpStatusClassifier hrClassifier;
    @Mock PerfSharedScoreDao sharedScoreDao;
    @Mock PerfDynitemMapper dynitemMapper;
    @Mock CycleSchemeAssembler schemeAssembler;
    @Mock PerfExternalFactResolver externalFactResolver;

    @Test
    void calculate_realEvaluateAndDeriveProducesScoresGradesAndRanks() {
        PerfCycle cycle = new PerfCycle();
        cycle.setId("c1");
        cycle.setCstate("4");
        Scheme scheme = scheme();
        when(schemeAssembler.assemble(any(PerfCycle.class), anySet())).thenReturn(scheme);
        when(externalFactResolver.resolveForRuntime(any(), any(), any()))
                .thenReturn(PerfResultExternalFacts.empty());
        PerfSheet first = sheet("s1", "user001");
        PerfSheet second = sheet("s2", "user002");
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(first, second));
        when(etaskMapper.listSkippedUnitIds("c1")).thenReturn(List.of());
        when(resolveFailMapper.listSkippedUnitIds("c1")).thenReturn(List.of());
        when(etaskMapper.listByCycle("c1")).thenReturn(List.of());
        when(scoreMapper.listSubmittedBySheet("s1")).thenReturn(List.of(score("s1", 90)));
        when(scoreMapper.listSubmittedBySheet("s2")).thenReturn(List.of(score("s2", 80)));
        when(keyeventMapper.listBySheet(any(), any())).thenReturn(List.of());
        when(sharedScoreDao.listBySheet(any())).thenReturn(List.of());
        HrEmpStatusClassifier.Snapshot hr = mock(HrEmpStatusClassifier.Snapshot.class);
        when(hr.statusCodes()).thenReturn(Map.of("user001", "2", "user002", "2"));
        when(hrClassifier.load()).thenReturn(hr);
        PerfFormalResultCalculator calculator = new PerfFormalResultCalculator(sheetDao, scoreMapper,
                etaskMapper, resolveFailMapper, keyeventMapper, hrClassifier, sharedScoreDao,
                dynitemMapper, schemeAssembler, new SchemeSnapshotLoader(), externalFactResolver);

        PerfFormalResultBatch batch = calculator.calculate(cycle);

        RosterGradeContext.Member a = batch.getMembers().get(0);
        RosterGradeContext.Member b = batch.getMembers().get(1);
        assertEquals(0, new BigDecimal("90").compareTo(a.getOutput().getTotalScore()));
        assertEquals("A", a.getOutput().getGrade().getFinalGrade());
        assertEquals(Long.valueOf(1), a.getOutput().getGrade().getRankNo());
        assertEquals(0, new BigDecimal("80").compareTo(b.getOutput().getTotalScore()));
        assertEquals("B", b.getOutput().getGrade().getFinalGrade());
        assertEquals(Long.valueOf(2), b.getOutput().getGrade().getRankNo());
        assertEquals(2, batch.getInputs().size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void calculate_inputSnapshotCarriesWorkbenchRowSetsForBaselineVersion() {
        //回归（2026-11-24 真机缺陷）：收口基线 v1 的 AFTERINPUT 必须带工作台行集合三键，
        //否则申诉恢复读不到 dynItems，会把当前动态行全部误判为后加行而静默删除
        PerfCycle cycle = new PerfCycle();
        cycle.setId("c1");
        cycle.setCstate("4");
        when(schemeAssembler.assemble(any(PerfCycle.class), anySet())).thenReturn(scheme());
        when(externalFactResolver.resolveForRuntime(any(), any(), any()))
                .thenReturn(PerfResultExternalFacts.empty());
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("s1", "user001")));
        when(etaskMapper.listSkippedUnitIds("c1")).thenReturn(List.of());
        when(resolveFailMapper.listSkippedUnitIds("c1")).thenReturn(List.of());
        when(etaskMapper.listByCycle("c1")).thenReturn(List.of());
        when(scoreMapper.listSubmittedBySheet("s1")).thenReturn(List.of(score("s1", 90)));
        when(keyeventMapper.listBySheet(any(), any())).thenReturn(List.of());
        when(sharedScoreDao.listBySheet("s1")).thenReturn(List.of());
        PerfDynitem dyn = new PerfDynitem();
        dyn.setId("dyn-1");
        dyn.setSheetid("s1");
        dyn.setCycleid("c1");
        dyn.setGroupid("ge");
        dyn.setIndkey("score");
        dyn.setValuesjson("{}");
        dyn.setSortcode(1);
        when(dynitemMapper.listBySheet("c1", "s1")).thenReturn(List.of(dyn));
        HrEmpStatusClassifier.Snapshot hr = mock(HrEmpStatusClassifier.Snapshot.class);
        when(hr.statusCodes()).thenReturn(Map.of("user001", "2"));
        when(hrClassifier.load()).thenReturn(hr);
        PerfFormalResultCalculator calculator = new PerfFormalResultCalculator(sheetDao, scoreMapper,
                etaskMapper, resolveFailMapper, keyeventMapper, hrClassifier, sharedScoreDao,
                dynitemMapper, schemeAssembler, new SchemeSnapshotLoader(), externalFactResolver);

        Map<String, Object> input = calculator.calculate(cycle).getInputs().get("user001");

        assertEquals(1, ((List<Map<String, Object>>) input.get("scoreRows")).size());
        assertNotNull(input.get("sharedRows"));
        List<Map<String, Object>> dynItems = (List<Map<String, Object>>) input.get("dynItems");
        assertEquals(1, dynItems.size());
        assertEquals("dyn-1", dynItems.get(0).get("id"));
    }

    @Test
    void calculate_traceObjkeysOnlyEnablesTracesForNamedPersons() {
        PerfCycle cycle = new PerfCycle();
        cycle.setId("c1");
        cycle.setCstate("4");
        Scheme scheme = scheme();
        when(schemeAssembler.assemble(any(PerfCycle.class), anySet())).thenReturn(scheme);
        when(externalFactResolver.resolveForRuntime(any(), any(), any()))
                .thenReturn(PerfResultExternalFacts.empty());
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(sheet("s1", "user001"), sheet("s2", "user002")));
        when(etaskMapper.listSkippedUnitIds("c1")).thenReturn(List.of());
        when(resolveFailMapper.listSkippedUnitIds("c1")).thenReturn(List.of());
        when(etaskMapper.listByCycle("c1")).thenReturn(List.of());
        when(scoreMapper.listSubmittedBySheet("s1")).thenReturn(List.of(score("s1", 90)));
        when(scoreMapper.listSubmittedBySheet("s2")).thenReturn(List.of(score("s2", 80)));
        when(keyeventMapper.listBySheet(any(), any())).thenReturn(List.of());
        when(sharedScoreDao.listBySheet(any())).thenReturn(List.of());
        HrEmpStatusClassifier.Snapshot hr = mock(HrEmpStatusClassifier.Snapshot.class);
        when(hr.statusCodes()).thenReturn(Map.of("user001", "2", "user002", "2"));
        when(hrClassifier.load()).thenReturn(hr);
        PerfFormalResultCalculator calculator = new PerfFormalResultCalculator(sheetDao, scoreMapper,
                etaskMapper, resolveFailMapper, keyeventMapper, hrClassifier, sharedScoreDao,
                dynitemMapper, schemeAssembler, new SchemeSnapshotLoader(), externalFactResolver);

        //默认链路（基线/提交）：全员留痕关闭，零构串
        PerfFormalResultBatch silent = calculator.calculate(cycle);
        assertTrue(silent.getMembers().stream()
                .allMatch(m -> m.getOutput().getTraces() == null || m.getOutput().getTraces().isEmpty()));

        //预览链路：只给目标人开留痕，其他人不受影响
        PerfFormalResultBatch traced = calculator.calculate(cycle, UnaryOperator.identity(),
                Set.of("user001"));
        var first = traced.getMembers().stream()
                .filter(m -> "user001".equals(m.getPerson().getObjkey())).findFirst().orElseThrow();
        var second = traced.getMembers().stream()
                .filter(m -> "user002".equals(m.getPerson().getObjkey())).findFirst().orElseThrow();
        assertFalse(first.getOutput().getTraces().isEmpty());
        assertTrue(second.getOutput().getTraces() == null || second.getOutput().getTraces().isEmpty());
    }

    private static Scheme scheme() {
        Scheme scheme = new Scheme();
        scheme.setNoGrade(false);
        scheme.setGradeJson("{\"distScope\":\"1\",\"grades\":["
                + "{\"key\":\"A\",\"name\":\"优秀\",\"sort\":1},{\"key\":\"B\",\"name\":\"合格\",\"sort\":2}],"
                + "\"gradeTree\":[{\"type\":\"rank\",\"children\":["
                + "{\"slot\":{\"type\":\"ratio\",\"maxRatio\":0.5},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"A\"}},"
                + "{\"slot\":{\"type\":\"rest\"},\"node\":{\"type\":\"leaf\",\"gradeKey\":\"B\"}}]}]}");
        Scheme.Group root = new Scheme.Group();
        root.setId("root");
        root.setGrpkey("g001");
        root.setParentId("NONE");
        root.setGrouptype("1");
        root.setChildaggr("weighted_sum");
        Scheme.Group eval = new Scheme.Group();
        eval.setId("ge");
        eval.setGrpkey("ge");
        eval.setParentId("root");
        eval.setGrouptype("2");
        eval.setWeight(new BigDecimal("100"));
        eval.setChildaggr("weighted_sum");
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("u1");
        unit.setGroupId("ge");
        unit.setUnitkey("self");
        unit.setUnitaggr("avg");
        unit.setItemagg("weighted_sum");
        unit.setWeight(new BigDecimal("100"));
        Scheme.Gitem item = new Scheme.Gitem();
        item.setId("gi1");
        item.setGroupId("ge");
        item.setIndkey("score");
        item.setWeight(new BigDecimal("100"));
        Scheme.ValueDef value = new Scheme.ValueDef();
        value.setValuekey("score");
        value.setValuetype("3");
        value.setScale(2);
        item.setValues(List.of(value));
        scheme.setGroups(List.of(root, eval));
        scheme.setUnits(List.of(unit));
        scheme.setGitems(List.of(item));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }

    private static PerfSheet sheet(String id, String objkey) {
        PerfSheet sheet = new PerfSheet();
        sheet.setId(id);
        sheet.setObjkey(objkey);
        sheet.setState("1");
        sheet.setExempttype("0");
        sheet.setRevision(0);
        return sheet;
    }

    private static PerfScore score(String sheetId, int value) {
        PerfScore score = new PerfScore();
        score.setSheetid(sheetId);
        score.setState("1");
        score.setSubmitted("1");
        score.setGroupid("ge");
        score.setUnitid("u1");
        score.setRaterkey("r1");
        score.setIndkey("score");
        score.setDynid("NONE");
        score.setValuesjson("{\"score\":" + value + "}");
        return score;
    }
}
