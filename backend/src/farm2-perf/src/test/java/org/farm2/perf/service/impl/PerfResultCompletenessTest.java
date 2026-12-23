package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfFormalResultBatch;
import org.farm2.perf.dto.cycle.PerfResultExternalFacts;
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.engine.grade.RosterGradeContext;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 结果完整性纯判定分支测试（R3c 内核重构）。
 * 判定分支与错误文案必须与原 PerfCalibrationServiceImpl.assertResultComplete 逐行等价。
 */
class PerfResultCompletenessTest {

    private final PerfResultCompleteness completeness = new PerfResultCompleteness();

    private static PerfResultCompleteness.SheetOutcome.SheetOutcomeBuilder base(String name) {
        return PerfResultCompleteness.SheetOutcome.builder().objname(name).snapshotPresent(true);
    }

    private static EngineOutput output(String score, boolean computable, String pendingReason) {
        EngineOutput output = new EngineOutput();
        output.setTotalScore(score == null ? null : new java.math.BigDecimal(score));
        output.setComputable(computable);
        output.setPendingReason(pendingReason);
        return output;
    }

    private static EngineOutput outputWithGrade(String score, String finalGrade, boolean notEntered) {
        EngineOutput output = output(score, true, null);
        EngineOutput.GradeResult grade = new EngineOutput.GradeResult();
        grade.setFinalGrade(finalGrade);
        grade.setNotEntered(notEntered);
        output.setGrade(grade);
        return output;
    }

    @Test
    void allComplete_whenNormalScoredAndSpecialExemptMixed() {
        PerfResultCompleteness.SheetOutcome normal = base("张三")
                .expectedResult(true).gradeRequired(true)
                .output(outputWithGrade("90", "A", false)).build();
        PerfResultCompleteness.SheetOutcome special = base("李四")
                .expectedResult(false).gradeRequired(true)
                .output(output(null, false, "EXEMPT")).build();

        assertDoesNotThrow(() -> completeness.assertComplete(List.of(normal, special)));
    }

    @Test
    void missingSnapshot_reportsFreezeMissing() {
        PerfResultCompleteness.SheetOutcome outcome =
                base("张三").snapshotPresent(false).build();

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> completeness.assertComplete(List.of(outcome)));
        assertTrue(error.getMessage().contains("结果完整性检查未通过"));
        assertTrue(error.getMessage().contains("张三：缺少冻结结果判定"));
    }

    @Test
    void nonExpectedResult_isSkippedEvenWhenNotComputable() {
        PerfResultCompleteness.SheetOutcome resigned = base("王五")
                .expectedResult(false).gradeRequired(true)
                .output(output(null, false, "RESIGNED")).build();

        assertDoesNotThrow(() -> completeness.assertComplete(List.of(resigned)));
    }

    @Test
    void nullOutput_reportsNoResult() {
        PerfResultCompleteness.SheetOutcome outcome = base("张三")
                .expectedResult(true).gradeRequired(true).output(null).build();

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> completeness.assertComplete(List.of(outcome)));
        assertTrue(error.getMessage().contains("张三：无计算结果"));
    }

    @Test
    void notComputable_reportsPendingReason() {
        PerfResultCompleteness.SheetOutcome outcome = base("张三")
                .expectedResult(true).gradeRequired(true)
                .output(output(null, false, "NO_VOTE")).build();

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> completeness.assertComplete(List.of(outcome)));
        assertTrue(error.getMessage().contains("张三：暂不能出分 NO_VOTE"));
    }

    @Test
    void missingTotalScore_reportedForRequiredResult() {
        PerfResultCompleteness.SheetOutcome outcome = base("张三")
                .expectedResult(true).gradeRequired(false)
                .output(output(null, true, null)).build();

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> completeness.assertComplete(List.of(outcome)));
        assertTrue(error.getMessage().contains("张三：缺少总分"));
    }

    @Test
    void gradeNotEntered_reportedWhenGradeRequired() {
        PerfResultCompleteness.SheetOutcome outcome = base("张三")
                .expectedResult(true).gradeRequired(true)
                .output(outputWithGrade("90", null, true)).build();

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> completeness.assertComplete(List.of(outcome)));
        assertTrue(error.getMessage().contains("张三：未进入最终等次"));
    }

    @Test
    void pureRecordProject_passesWithoutScoreButGradeGateStillApplies() {
        //原行为穿透：纯记录项目免 computable/总分两关，但若 gradeRequired 且无等次仍报未进等次
        EngineOutput noGrade = output(null, false, "TOTAL_NULL");
        PerfResultCompleteness.SheetOutcome withoutGradeGate = base("项目甲")
                .expectedResult(true).gradeRequired(false).pureRecordProject(true)
                .output(noGrade).build();
        assertDoesNotThrow(() -> completeness.assertComplete(List.of(withoutGradeGate)));

        PerfResultCompleteness.SheetOutcome withGradeGate = base("项目乙")
                .expectedResult(true).gradeRequired(true).pureRecordProject(true)
                .output(noGrade).build();
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> completeness.assertComplete(List.of(withGradeGate)));
        assertTrue(error.getMessage().contains("项目乙：未进入最终等次"));
    }

    /*---------------- 申诉办结内存全场闸（assertBatchComplete 适配器，R3c 端点 18） ----------------*/

    @Test
    void batchComplete_passesWhenEveryFrozenExpectationMetByInMemoryBatch() {
        PerfFormalResultBatch batch = batchWith("张三", outputWithGrade("90", "A", false),
                "李四", outputWithGrade("80", "B", false));
        PerfSheet zhang = sheetWithFrozenSnapshot("s1", "张三", batch, 0);
        PerfSheet li = sheetWithFrozenSnapshot("s2", "李四", batch, 1);

        assertDoesNotThrow(() -> completeness.assertBatchComplete(List.of(zhang, li), batch));
    }

    @Test
    void batchComplete_blocksWhenLinkedMemberKnockedOutOfGrade() {
        //目标人张三完整，但联动人李四内存重算后未进等次：办结必须整笔拦在写库之前
        PerfFormalResultBatch batch = batchWith("张三", outputWithGrade("90", "A", false),
                "李四", outputWithGrade("70", null, true));
        PerfSheet zhang = sheetWithFrozenSnapshot("s1", "张三", batch, 0);
        PerfSheet li = sheetWithFrozenSnapshot("s2", "李四", batch, 1);

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> completeness.assertBatchComplete(List.of(zhang, li), batch));
        assertTrue(error.getMessage().contains("结果完整性检查未通过"));
        assertTrue(error.getMessage().contains("李四：未进入最终等次"));
    }

    @Test
    void batchComplete_reportsFreezeMissingWhenSheetResultJsonBlank() {
        PerfFormalResultBatch batch = batchWith("张三", outputWithGrade("90", "A", false));
        PerfSheet blank = new PerfSheet();
        blank.setId("s9");
        blank.setObjkey("张三");
        blank.setObjname("张三");
        blank.setResultjson(null);

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> completeness.assertBatchComplete(List.of(blank), batch));
        assertTrue(error.getMessage().contains("张三：缺少冻结结果判定"));
    }

    private static PerfFormalResultBatch batchWith(String firstObj, EngineOutput firstOutput,
                                                    Object... rest) {
        PerfFormalResultBatch batch = new PerfFormalResultBatch();
        Scheme scheme = new Scheme();
        scheme.setNoGrade(false);
        batch.setScheme(scheme);
        batch.setExternalFacts(PerfResultExternalFacts.empty());
        batch.getMembers().add(member(firstObj, firstOutput));
        for (int i = 0; i < rest.length; i += 2) {
            batch.getMembers().add(member((String) rest[i], (EngineOutput) rest[i + 1]));
        }
        return batch;
    }

    private static RosterGradeContext.Member member(String objkey, EngineOutput output) {
        EngineInput.Person person = new EngineInput.Person();
        person.setObjkey(objkey);
        person.setExempttype("0");
        RosterGradeContext.Member member = new RosterGradeContext.Member();
        member.setPerson(person);
        member.setOutput(output);
        return member;
    }

    private static PerfSheet sheetWithFrozenSnapshot(String sheetId, String objkey,
                                                      PerfFormalResultBatch batch, int memberIndex) {
        PerfSheet sheet = new PerfSheet();
        sheet.setId(sheetId);
        sheet.setObjkey(objkey);
        sheet.setObjname(objkey);
        sheet.setState("1");
        PerfSheetResultSnapshot frozen = PerfResultChangeKernel.resultSnapshot(
                batch.getMembers().get(memberIndex), batch.getScheme());
        sheet.setResultjson(JSON.toJSONString(frozen));
        return sheet;
    }

    @Test
    void multipleErrors_areJoinedInOneMessage() {
        PerfResultCompleteness.SheetOutcome first = base("张三")
                .expectedResult(true).gradeRequired(true).output(null).build();
        PerfResultCompleteness.SheetOutcome second = base("李四")
                .expectedResult(true).gradeRequired(false)
                .output(output(null, true, null)).build();

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> completeness.assertComplete(List.of(first, second)));
        assertTrue(error.getMessage().contains("张三：无计算结果"));
        assertTrue(error.getMessage().contains("李四：缺少总分"));
    }

    /*---------------- R4a 第三装配口：落库 DB 适配器（loadCycleOutcomes/assertCompleteByCycle/collectErrors） ----------------*/

    /** 构造一个字段注入 mock DAO 的判定组件（纯判定无参构造仍可用，DB 路径靠 ReflectionTestUtils 注入）。 */
    private PerfResultCompleteness withMockDao(List<PerfSheet> sheets) {
        PerfSheetDao sheetDao = mock(PerfSheetDao.class);
        when(sheetDao.listByCycle("c1")).thenReturn(sheets);
        PerfResultCompleteness c = new PerfResultCompleteness();
        ReflectionTestUtils.setField(c, "sheetDao", sheetDao);
        return c;
    }

    private PerfSheet frozenSheet(String id, String name, boolean expected, boolean gradeRequired,
                                  boolean pureRecord, EngineOutput out) {
        PerfSheet sheet = new PerfSheet();
        sheet.setId(id);
        sheet.setObjname(name);
        sheet.setState("1");
        PerfSheetResultSnapshot snap = new PerfSheetResultSnapshot();
        snap.setExpectedResult(expected);
        snap.setGradeRequired(gradeRequired);
        snap.setPureRecordProject(pureRecord);
        snap.setOutput(out);
        sheet.setResultjson(JSON.toJSONString(snap));
        return sheet;
    }

    @Test
    void loadCycleOutcomes_mapsBlankAndFrozenRows() {
        PerfSheet blank = new PerfSheet();
        blank.setId("s0");
        blank.setObjname("空快照");
        blank.setResultjson(null);
        PerfSheet normal = frozenSheet("s1", "张三", true, true, false, outputWithGrade("90", "A", false));
        PerfResultCompleteness c = withMockDao(List.of(blank, normal));

        List<PerfResultCompleteness.SheetOutcome> outcomes = c.loadCycleOutcomes("c1");
        assertEquals(2, outcomes.size());
        assertFalse(outcomes.get(0).isSnapshotPresent());
        assertEquals("空快照", outcomes.get(0).getObjname());
        assertTrue(outcomes.get(1).isSnapshotPresent());
        assertTrue(outcomes.get(1).isExpectedResult());
        assertTrue(outcomes.get(1).isGradeRequired());
        assertEquals("90", outcomes.get(1).getOutput().getTotalScore().toPlainString());
    }

    @Test
    void assertCompleteByCycle_throwsWhenAnyRowIncomplete() {
        PerfSheet bad = frozenSheet("s1", "张三", true, true, false, null);
        PerfResultCompleteness c = withMockDao(List.of(bad));

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> c.assertCompleteByCycle("c1"));
        assertTrue(error.getMessage().contains("张三：无计算结果"));
    }

    @Test
    void assertCompleteByCycle_passesWhenAllComplete() {
        PerfSheet ok = frozenSheet("s1", "张三", true, true, false, outputWithGrade("90", "A", false));
        PerfResultCompleteness c = withMockDao(List.of(ok));
        assertDoesNotThrow(() -> c.assertCompleteByCycle("c1"));
    }

    @Test
    void collectErrors_returnsNamesWithoutThrowing() {
        PerfSheet bad = frozenSheet("s1", "张三", true, true, false, null);
        PerfResultCompleteness c = withMockDao(List.of(bad));

        List<String> errors = c.collectErrors(c.loadCycleOutcomes("c1"));
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("张三：无计算结果"));
    }
}
