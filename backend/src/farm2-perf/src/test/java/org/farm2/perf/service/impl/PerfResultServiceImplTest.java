package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfPublicMapper;
import org.farm2.perf.dao.PerfRversionDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfRversion;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.cycle.PerfCalibrationSheetView;
import org.farm2.perf.dto.cycle.PerfFormalResultBatch;
import org.farm2.perf.dto.result.PerfMineHistoryPoint;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.dto.result.PerfMineResultView;
import org.farm2.perf.engine.grade.RosterGradeContext;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 本人结果域单测（P5-R2c，详设 §6.1/§13.1）。
 * 阶段闸/属主硬条/白名单键集合/只取本人 input/匿名行映射在 mock 层钉死；
 * 真实算分与 SQL 属主过滤的正确性进真机清单。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfResultServiceImplTest {

    private static final String CYCLE = "c1";
    private static final String ME = "zhangsan";
    private static final String OTHER = "lisi";
    private static final String GRADE_JSON = "{\"grades\":["
            + "{\"key\":\"A\",\"name\":\"优秀\",\"sort\":1},"
            + "{\"key\":\"B\",\"name\":\"合格\",\"sort\":2}],\"distScope\":\"1\",\"gradeTree\":[]}";

    @Mock PerfCycleDao cycleDao;
    @Mock PerfSheetMapper sheetMapper;
    @Mock org.farm2.perf.dao.PerfSheetDao sheetDao;
    @Mock PerfPublicMapper publicMapper;
    @Mock PerfFormalResultCalculator calculator;
    @Mock PerfCalibrationInputService inputService;
    @Mock ConfSnapshotParser snapshotParser;
    @Mock PerfRversionDao rversionDao;

    private PerfResultServiceImpl service;
    private PerfCycle cycle;
    private PerfSheet sheet;

    @BeforeEach
    void setUp() {
        //history 走真实装配器（cycleDao/snapshotParser 仍是 mock），mine 路径不经过它
        PerfHistoryAssembler historyAssembler = new PerfHistoryAssembler(cycleDao, snapshotParser);
        service = new PerfResultServiceImpl(cycleDao, sheetMapper, publicMapper, calculator,
                inputService, snapshotParser, rversionDao, historyAssembler, sheetDao);
        cycle = new PerfCycle();
        cycle.setId(CYCLE);
        cycle.setState("1");
        cycle.setCstate("6");
        cycle.setName("2026 年度考核");
        cycle.setBegindate("20260101");
        cycle.setEnddate("20261231");
        cycle.setPublishend("20261127235959");
        cycle.setAppealend("20261130235959");
        cycle.setResultrev(3);
        sheet = new PerfSheet();
        sheet.setId("s1");
        sheet.setState("1");
        sheet.setCycleid(CYCLE);
        sheet.setObjkey(ME);
        sheet.setObjname("张三");
        sheet.setOrgname("研发部");
        sheet.setSstate("6");
        sheet.setExempttype("0");
        sheet.setResultjson("{\"resultVersionId\":\"rv1\"}");
        when(cycleDao.findById(CYCLE)).thenReturn(cycle);
        when(sheetMapper.findByCycleAndObjkey(CYCLE, ME)).thenReturn(sheet);
        when(snapshotParser.parse(cycle)).thenReturn(snapshot(false, GRADE_JSON));
        when(publicMapper.listSheetIdsByCycle(CYCLE)).thenReturn(List.of("s1"));
        when(calculator.calculate(eq(cycle), any(), anySet())).thenAnswer(inv -> batchWith(true));
    }

    @Test
    void mine_state6Owner_assemblesWhiteListView() {
        stubEvidenceRows();

        PerfMineResultView view = service.mine(CYCLE, ME);

        assertEquals(CYCLE, view.getCycleId());
        assertEquals("2026 年度考核", view.getCycleName());
        assertEquals("6", view.getCstate());
        assertEquals("20260101", view.getBeginDate());
        assertEquals("20261231", view.getEndDate());
        assertEquals("20261127235959", view.getPublishEnd());
        assertEquals("20261130235959", view.getAppealEnd());
        assertEquals("s1", view.getSheetId());
        assertEquals("张三", view.getObjname());
        assertEquals("研发部", view.getOrgname());
        assertTrue(view.isInPublicList());
        assertFalse(view.isNoGrade());
        assertEquals(0, new BigDecimal("91.2500").compareTo(view.getTotalscore()));
        assertEquals("A", view.getGrade());
        assertEquals("优秀", view.getGradeName());
        assertEquals(2L, view.getRankNo());
        assertEquals(18, view.getRosterSize());
        assertEquals(3, view.getResultRev());
        assertEquals("rv1", view.getResult().getResultVersionId());
        //证据行经过白名单 DTO 转一道；匿名行 raterKey 保持脱敏
        assertEquals(1, view.getScoreRows().size());
        assertNull(view.getScoreRows().get(0).getRaterKey());
        assertEquals("u1|ANON_1", view.getScoreRows().get(0).getChannelKey());
        assertEquals(1, view.getSharedRows().size());
        assertEquals(1, view.getDynRows().size());
        assertTrue(view.getFileMetas().containsKey("score"));
        //只取本人 input，他人输入不得搭车
        assertEquals("mine", view.getInput().get("scope"));
        assertFalse(view.getInput().containsKey(OTHER));
        //留痕只给本人开
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Set<String>> traceCap = ArgumentCaptor.forClass(Set.class);
        verify(calculator).calculate(eq(cycle), any(), traceCap.capture());
        assertEquals(Set.of(ME), traceCap.getValue());
    }

    @Test
    void mine_topLevelKeySetPinned() {
        stubEvidenceRows();
        PerfMineResultView view = service.mine(CYCLE, ME);

        //顶层白名单键集合钉死：扩列必须同步改契约与本断言；禁止实体直通
        JSONObject json = JSON.parseObject(JSON.toJSONString(view));
        //appealAdjustedTime 为条件键（无申诉办结版本时为 null，fastjson 不输出），单独在标签用例验证
        assertEquals(Set.of("cycleId", "cycleName", "cstate", "beginDate", "endDate",
                "publishEnd", "appealEnd",
                "sheetId", "objname", "orgname", "sstate", "exempttype", "inPublicList",
                "noGrade", "totalscore", "grade", "gradeName", "rankNo", "rosterSize",
                "resigned", "expectedReason", "resultRev", "appealAdjusted",
                "scheme", "input", "result", "scoreRows", "sharedRows", "dynRows", "fileMetas"),
                json.keySet());
        assertFalse(json.containsKey("objkey"));
        assertFalse(json.containsKey("coef"));
        assertFalse(json.containsKey("origrade"));
    }

    @Test
    void mine_appealFinishVersionFlagsAdjustedWithTime() {
        stubEvidenceRows();
        PerfRversion appealVersion = new PerfRversion();
        appealVersion.setId("rv1");
        appealVersion.setSource("2");
        appealVersion.setCtime("20261124170000");
        when(rversionDao.findById("rv1")).thenReturn(appealVersion);

        PerfMineResultView view = service.mine(CYCLE, ME);

        assertTrue(view.isAppealAdjusted());
        assertEquals("20261124170000", view.getAppealAdjustedTime());
    }

    @Test
    void mine_calibrationVersionDoesNotFlagAdjusted() {
        stubEvidenceRows();
        PerfRversion calibrationVersion = new PerfRversion();
        calibrationVersion.setId("rv1");
        calibrationVersion.setSource("1");
        when(rversionDao.findById("rv1")).thenReturn(calibrationVersion);

        PerfMineResultView view = service.mine(CYCLE, ME);

        assertFalse(view.isAppealAdjusted());
        assertNull(view.getAppealAdjustedTime());
    }

    @Test
    void mine_state5AndEarlyStatesRejectedBeforeCalculation() {
        for (String cstate : List.of("1", "2", "3", "4", "5")) {
            cycle.setCstate(cstate);
            RuntimeException error = assertThrows(RuntimeException.class, () -> service.mine(CYCLE, ME));
            assertTrue(error.getMessage().contains("尚未开始公示"));
        }
        verify(calculator, never()).calculate(any(), any(), anySet());
    }

    @Test
    void mine_state7StillReadable() {
        cycle.setCstate("7");
        PerfMineResultView view = service.mine(CYCLE, ME);
        assertEquals("7", view.getCstate());
        assertEquals("A", view.getGrade());
    }

    @Test
    void mine_state8Rejected() {
        cycle.setCstate("8");
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.mine(CYCLE, ME));
        assertTrue(error.getMessage().contains("已停止"));
        verify(calculator, never()).calculate(any(), any(), anySet());
    }

    @Test
    void mine_nonRosterRejected() {
        when(sheetMapper.findByCycleAndObjkey(CYCLE, "outsider")).thenReturn(null);
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.mine(CYCLE, "outsider"));
        assertTrue(error.getMessage().contains("花名册"));
        verify(calculator, never()).calculate(any(), any(), anySet());
    }

    @Test
    void mine_blankLoginRejected() {
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.mine(CYCLE, "  "));
        assertTrue(error.getMessage().contains("登录状态"));
    }

    @Test
    void mine_noGradeProjectShowsBuDingDangWithoutGrade() {
        when(snapshotParser.parse(cycle)).thenReturn(snapshot(true,
                "{\"grades\":[],\"distScope\":null,\"gradeTree\":[]}"));
        when(calculator.calculate(eq(cycle), any(), anySet())).thenAnswer(inv -> batchWith(false));

        PerfMineResultView view = service.mine(CYCLE, ME);

        assertTrue(view.isNoGrade());
        assertNull(view.getGrade());
        assertEquals("不定档", view.getGradeName());
    }

    @Test
    void mine_specialSheetWithNullOutputKeepsExemptContext() {
        sheet.setExempttype("2");
        PerfFormalResultBatch batch = batchWith(true);
        RosterGradeContext.Member member = batch.getMembers().get(0);
        member.getPerson().setExempttype("2");
        member.setOutput(null);
        when(calculator.calculate(eq(cycle), any(), anySet())).thenReturn(batch);

        PerfMineResultView view = service.mine(CYCLE, ME);

        assertNull(view.getTotalscore());
        assertNull(view.getGrade());
        assertNull(view.getGradeName());
        assertEquals("EXEMPT", view.getExpectedReason());
        assertEquals("2", view.getExempttype());
    }

    @Test
    void mine_notInPublicListFlagFalseButResultStillComplete() {
        //本人反馈与名单解耦：不入选照样看完整结果（详设 §6.1）
        when(publicMapper.listSheetIdsByCycle(CYCLE)).thenReturn(List.of());
        PerfMineResultView view = service.mine(CYCLE, ME);
        assertFalse(view.isInPublicList());
        assertEquals("A", view.getGrade());
    }

    /*--------------------------------- viewBySheetId 他人结果通道（147 端点） ---------------------------------*/

    @Test
    void viewBySheetId_otherPersonAllowedAndAssemblesSameWhiteListView() {
        stubEvidenceRows();
        //考核表属主是别人：viewBySheetId 不做属主硬条，装配仍以表内 OBJKEY 为目标人
        PerfSheet otherSheet = new PerfSheet();
        otherSheet.setId("s-other");
        otherSheet.setState("1");
        otherSheet.setCycleid(CYCLE);
        otherSheet.setObjkey(OTHER);
        otherSheet.setObjname("李四");
        otherSheet.setSstate("6");
        otherSheet.setExempttype("0");
        otherSheet.setResultjson("{\"resultVersionId\":\"rv1\"}");
        when(sheetDao.findById("s-other")).thenReturn(otherSheet);
        //目标人换成李四，计算器批次需含李四成员
        when(calculator.calculate(eq(cycle), any(), anySet())).thenAnswer(inv -> batchWithPerson(OTHER, true));

        PerfMineResultView view = service.viewBySheetId("s-other");

        assertEquals("s-other", view.getSheetId());
        assertEquals("李四", view.getObjname());
        assertEquals(CYCLE, view.getCycleId());
        assertEquals("A", view.getGrade());
        assertEquals(0, new BigDecimal("91.2500").compareTo(view.getTotalscore()));
    }

    @Test
    void viewBySheetId_blankAndMissingSheetRejected() {
        RuntimeException blank = assertThrows(RuntimeException.class, () -> service.viewBySheetId("  "));
        assertTrue(blank.getMessage().contains("考核表 ID"));
        when(sheetDao.findById("gone")).thenReturn(null);
        RuntimeException missing = assertThrows(RuntimeException.class, () -> service.viewBySheetId("gone"));
        assertTrue(missing.getMessage().contains("考核表不存在"));
    }

    @Test
    void viewBySheetId_invalidStateSheetRejected() {
        PerfSheet dead = new PerfSheet();
        dead.setId("s-dead");
        dead.setState("0");
        dead.setCycleid(CYCLE);
        when(sheetDao.findById("s-dead")).thenReturn(dead);

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.viewBySheetId("s-dead"));
        assertTrue(error.getMessage().contains("考核表不存在"));
        verify(cycleDao, never()).findById(any());
    }

    @Test
    void viewBySheetId_beforePublicityRejectedBySameCycleGate() {
        when(sheetDao.findById("s1")).thenReturn(sheet);
        cycle.setCstate("5");

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.viewBySheetId("s1"));
        assertTrue(error.getMessage().contains("尚未开始公示"));
        verify(calculator, never()).calculate(any(), any(), anySet());
    }

    @Test
    void viewBySheetId_archivedCycleRejected() {
        when(sheetDao.findById("s1")).thenReturn(sheet);
        cycle.setArchstate("1");

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.viewBySheetId("s1"));
        assertTrue(error.getMessage().contains("归档"));
    }

    /*--------------------------------- history 历次序列（点码 149） ---------------------------------*/

    @Test
    void history_blankLoginRejected() {
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.history("  "));
        assertTrue(error.getMessage().contains("登录状态"));
        verify(sheetMapper, never()).listMyHistoryScores(any());
    }

    @Test
    void history_trimsLoginBeforeQuery() {
        when(sheetMapper.listMyHistoryScores(ME)).thenReturn(List.of());

        service.history("  " + ME + "  ");

        verify(sheetMapper).listMyHistoryScores(ME);
    }

    @Test
    void history_noRowsReturnsEmptyAndSkipsSnapshotLoad() {
        when(sheetMapper.listMyHistoryScores(ME)).thenReturn(List.of());

        PerfMineHistoryView view = service.history(ME);

        assertTrue(view.getPoints().isEmpty());
        assertTrue(view.getGradeScale().isEmpty());
        verify(cycleDao, never()).findSnapshotsByIds(any());
    }

    @Test
    void history_mapsRowsWithGradeNameArchiveAndSpecialFlags() {
        when(sheetMapper.listMyHistoryScores(ME)).thenReturn(List.of(
                historyRow("c-old", "2025 年度考核", "7", "1", "20250101", "20251231",
                        "s-old", new BigDecimal("88.5000"), "B", 5L, "0"),
                historyRow(CYCLE, "2026 年度考核", "6", "0", "20260101", "20261231",
                        "s-new", new BigDecimal("91.2500"), "A", 2L, "2")));
        PerfCycle oldCycle = new PerfCycle();
        oldCycle.setId("c-old");
        oldCycle.setConfjson(GRADE_JSON);
        PerfCycle newCycle = new PerfCycle();
        newCycle.setId(CYCLE);
        newCycle.setConfjson(GRADE_JSON);
        when(cycleDao.findSnapshotsByIds(any())).thenReturn(List.of(oldCycle, newCycle));
        when(snapshotParser.parse(any())).thenReturn(snapshot(false, GRADE_JSON));

        PerfMineHistoryView view = service.history(ME);
        List<PerfMineHistoryPoint> points = view.getPoints();

        assertEquals(2, points.size());
        //排序沿用 mapper 返回序（SQL 已按考核期间止日升序）
        PerfMineHistoryPoint first = points.get(0);
        assertEquals("c-old", first.getCycleId());
        assertEquals("2025 年度考核", first.getCycleName());
        assertEquals("7", first.getCstate());
        assertTrue(first.isArchived());
        assertEquals(0, new BigDecimal("88.5000").compareTo(first.getTotalscore()));
        assertEquals("B", first.getGrade());
        assertEquals("合格", first.getGradeName());
        assertEquals(5L, first.getRankNo());
        assertFalse(first.isSpecial());
        PerfMineHistoryPoint second = points.get(1);
        assertFalse(second.isArchived());
        assertEquals("优秀", second.getGradeName());
        assertTrue(second.isSpecial()); //EXEMPTTYPE=2
        assertEquals("20261231", second.getEndDate());
        assertEquals("s-new", second.getSheetId());
        //统一标尺取最新周期字典，按 sort 升序
        assertEquals(2, view.getGradeScale().size());
        assertEquals("A", view.getGradeScale().get(0).getKey());
        assertEquals("优秀", view.getGradeScale().get(0).getName());
        assertEquals(1, view.getGradeScale().get(0).getSort());
        assertEquals("B", view.getGradeScale().get(1).getKey());
    }

    @Test
    void history_gradeScaleFollowsLatestCycleDictionary() {
        //老周期字典 A/B，最新周期改为 A/C：标尺必须以最新周期为准，历史 B 档落标尺外
        String latestGradeJson = "{\"grades\":["
                + "{\"key\":\"A\",\"name\":\"优秀\",\"sort\":1},"
                + "{\"key\":\"C\",\"name\":\"待改进\",\"sort\":2}],\"distScope\":\"1\",\"gradeTree\":[]}";
        when(sheetMapper.listMyHistoryScores(ME)).thenReturn(List.of(
                historyRow("c-old", "2025 年度考核", "7", "1", "20250101", "20251231",
                        "s-old", new BigDecimal("88.5000"), "B", 5L, "0"),
                historyRow(CYCLE, "2026 年度考核", "7", "0", "20260101", "20261231",
                        "s-new", new BigDecimal("91.2500"), "A", 2L, "0")));
        PerfCycle oldCycle = new PerfCycle();
        oldCycle.setId("c-old");
        oldCycle.setConfjson(GRADE_JSON);
        PerfCycle newCycle = new PerfCycle();
        newCycle.setId(CYCLE);
        newCycle.setConfjson(latestGradeJson);
        when(cycleDao.findSnapshotsByIds(any())).thenReturn(List.of(oldCycle, newCycle));
        when(snapshotParser.parse(any())).thenAnswer(inv -> {
            PerfCycle arg = inv.getArgument(0);
            return snapshot(false, CYCLE.equals(arg.getId()) ? latestGradeJson : GRADE_JSON);
        });

        PerfMineHistoryView view = service.history(ME);

        //标尺只有最新周期的 A/C，不含老周期的 B
        assertEquals(List.of("A", "C"),
                view.getGradeScale().stream().map(PerfMineHistoryView.GradeScaleItem::getKey).toList());
        assertEquals("待改进", view.getGradeScale().get(1).getName());
        //历史点自己的等次名仍按各自周期字典翻译，事实不丢
        assertEquals("合格", view.getPoints().get(0).getGradeName());
    }

    @Test
    void history_brokenSnapshotFallsBackToRawGradeKeyWithoutThrowing() {
        when(sheetMapper.listMyHistoryScores(ME)).thenReturn(List.of(
                historyRow(CYCLE, "2026 年度考核", "7", "1", "20260101", "20261231",
                        "s1", new BigDecimal("91.2500"), "A", 2L, "0")));
        PerfCycle broken = new PerfCycle();
        broken.setId(CYCLE);
        broken.setConfjson("broken-json");
        when(cycleDao.findSnapshotsByIds(any())).thenReturn(List.of(broken));
        when(snapshotParser.parse(any())).thenThrow(new RuntimeException("CONFJSON 解析失败"));

        PerfMineHistoryView view = service.history(ME);

        //单周期快照损坏不拖垮整条历史线：等次名回落原始 key，标尺空表交由前端只画分数线
        assertEquals(1, view.getPoints().size());
        assertEquals("A", view.getPoints().get(0).getGradeName());
        assertTrue(view.getPoints().get(0).isArchived());
        assertTrue(view.getGradeScale().isEmpty());
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private static Map<String, Object> historyRow(String cycleId, String cycleName, String cstate,
                                                  String archstate, String beginDate, String endDate,
                                                  String sheetId, BigDecimal score, String grade,
                                                  Long rankNo, String exempttype) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("CYCLEID", cycleId);
        row.put("CYCLENAME", cycleName);
        row.put("CSTATE", cstate);
        row.put("ARCHSTATE", archstate);
        row.put("BEGINDATE", beginDate);
        row.put("ENDDATE", endDate);
        row.put("SHEETID", sheetId);
        row.put("TOTALSCORE", score);
        row.put("GRADE", grade);
        row.put("RANKNO", rankNo);
        row.put("EXEMPTTYPE", exempttype);
        return row;
    }

    private void stubEvidenceRows() {
        doAnswer(inv -> {
            PerfCalibrationSheetView scratch = inv.getArgument(0);
            PerfCalibrationSheetView.ScoreRow score = new PerfCalibrationSheetView.ScoreRow();
            score.setId("sc1");
            score.setUnitId("u1");
            score.setChannelKey("u1|ANON_1");
            score.setRaterKey(null); //匿名单元脱敏
            score.setValues(new LinkedHashMap<>(Map.of("v001", "90")));
            scratch.getScoreRows().add(score);
            PerfCalibrationSheetView.SharedRow shared = new PerfCalibrationSheetView.SharedRow();
            shared.setId("sh1");
            scratch.getSharedRows().add(shared);
            PerfCalibrationSheetView.DynRow dyn = new PerfCalibrationSheetView.DynRow();
            dyn.setId("d1");
            scratch.getDynRows().add(dyn);
            scratch.getFileMetas().put("score", Map.of());
            return null;
        }).when(inputService).fillView(any(), any(), any(), any());
    }

    private PerfFormalResultBatch batchWith(boolean withGrade) {
        return batchWithPerson(ME, withGrade);
    }

    /** viewBySheetId 他人通道用：批次目标人可指定为任意登录名 */
    private PerfFormalResultBatch batchWithPerson(String objkey, boolean withGrade) {
        PerfFormalResultBatch batch = new PerfFormalResultBatch();
        Scheme scheme = new Scheme();
        scheme.setNoGrade(!withGrade);
        batch.setScheme(scheme);
        EngineInput.Person person = new EngineInput.Person();
        person.setObjkey(objkey);
        person.setExempttype("0");
        person.setResigned(false);
        EngineOutput output = new EngineOutput();
        output.setPersonKey(ME);
        output.setTotalScore(new BigDecimal("91.2500"));
        if (withGrade) {
            EngineOutput.GradeResult gradeResult = new EngineOutput.GradeResult();
            gradeResult.setFinalGrade("A");
            gradeResult.setRankNo(2L);
            gradeResult.setRosterSize(18);
            output.setGrade(gradeResult);
        }
        RosterGradeContext.Member member = new RosterGradeContext.Member();
        member.setPerson(person);
        member.setOutput(output);
        batch.setMembers(List.of(member));
        //全场 inputs 含他人，服务只能取本人键
        Map<String, Map<String, Object>> inputs = new LinkedHashMap<>();
        inputs.put(ME, new LinkedHashMap<>(Map.of("scope", "mine")));
        inputs.put(OTHER, new LinkedHashMap<>(Map.of("scope", "others")));
        batch.setInputs(inputs);
        return batch;
    }

    private static ConfSnapshot snapshot(boolean noGrade, String gradeJson) {
        ConfSnapshot snapshot = new ConfSnapshot();
        snapshot.setVersion(4);
        ConfSnapshot.Project project = new ConfSnapshot.Project();
        project.setNoGrade(noGrade);
        project.setGradeJson(gradeJson);
        snapshot.setProject(project);
        return snapshot;
    }
}
