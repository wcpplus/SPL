package org.farm2.perf.analysis;

import org.farm2.perf.analysis.dto.PerfAnalysisQueryRows;
import org.farm2.perf.analysis.dto.PerfAnalysisTrend;
import org.farm2.perf.analysis.utils.PerfAnalysisTrendCalculator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PerfAnalysisTrendCalculatorTest {
    private static final String AB = """
            {"grades":[{"key":"B","name":"良好","sort":2},{"key":"A","name":"优秀","sort":1}]}
            """;
    private static final String AB_RENAMED = """
            {"grades":[{"key":"A","name":"卓越","sort":1},{"key":"B","name":"达标","sort":2}]}
            """;
    private static final String BA = """
            {"grades":[{"key":"B","name":"良好","sort":1},{"key":"A","name":"优秀","sort":2}]}
            """;
    private static final String ABE = """
            {"grades":[{"key":"A","name":"优秀","sort":1},{"key":"B","name":"良好","sort":2},{"key":"E","name":"杰出","sort":3}]}
            """;
    private static final String ABC = """
            {"grades":[{"key":"A","name":"优秀","sort":1},{"key":"B","name":"良好","sort":2},{"key":"C","name":"合格","sort":3}]}
            """;

    @Test
    void renamedGradesAlignByKeyAndKeepFrozenNamesWithMarks() {
        List<PerfAnalysisQueryRows.CycleAggregate> history = List.of(
                cycle("PREV", false, AB, 2, 2, 2, 0, "160"),
                cycle("CUR", false, AB_RENAMED, 3, 2, 2, 1, "170"));

        PerfAnalysisTrend result = PerfAnalysisTrendCalculator.calculate("CUR", "项目", history, List.of(
                grade("PREV", "A", 1), grade("PREV", "B", 1), grade("CUR", "A", 2)));

        assertTrue(result.isComparable());
        // 图例取最新周期名称与排序
        assertEquals(List.of("A", "B"), result.getStructureGrades().stream()
                .map(PerfAnalysisTrend.GradeItem::getKey).toList());
        assertEquals("卓越", result.getStructureGrades().get(0).getName());
        PerfAnalysisTrend.CyclePoint previous = result.getCycles().get(0);
        PerfAnalysisTrend.CyclePoint current = result.getCycles().get(1);
        assertEquals(new BigDecimal("80.0000"), previous.getAverageScore());
        assertEquals(new BigDecimal("85.0000"), current.getAverageScore());
        assertEquals(new BigDecimal("5.0000"), current.getAverageScoreDelta());
        assertEquals(1, current.getParticipantDelta());
        assertTrue(current.isCurrent());
        // 各周期保留自己的冻结名称；与最新名称不同的档打 renamed 标记
        assertEquals("优秀", previous.getGrades().get(0).getName());
        assertTrue(previous.getGrades().get(0).isRenamed());
        assertTrue(previous.getGrades().get(1).isRenamed());
        assertFalse(current.getGrades().get(0).isRenamed());
        assertEquals("卓越", current.getGrades().get(0).getName());
        assertEquals(new BigDecimal("100.0000"), current.getGrades().get(0).getPercentage());
        assertEquals(new BigDecimal("50.0000"), previous.getGrades().get(0).getPercentage());
        assertTrue(result.getStructureMessage().contains("名称不同"));
        assertTrue(result.getStructureMessage().contains("A"));
    }

    @Test
    void differentGradeOrderStillAlignsByKeyUsingLatestSort() {
        PerfAnalysisTrend result = PerfAnalysisTrendCalculator.calculate("CUR", "项目", List.of(
                cycle("PREV", false, AB, 1, 0, 1, 0, null),
                cycle("CUR", false, BA, 1, 0, 1, 0, null)), List.of(
                grade("PREV", "A", 1), grade("CUR", "B", 1)));

        // 旧逻辑此处判不可比；新逻辑按 key 认身份，图例顺序跟最新周期
        assertTrue(result.isComparable());
        assertEquals(List.of("B", "A"), result.getStructureGrades().stream()
                .map(PerfAnalysisTrend.GradeItem::getKey).toList());
        PerfAnalysisTrend.CyclePoint previous = result.getCycles().get(0);
        assertEquals(1, previous.getGrades().stream()
                .filter(grade -> "A".equals(grade.getKey())).findFirst().orElseThrow().getCount());
        assertEquals("各周期等次结构一致，按进入定档人数占比比较", result.getStructureMessage());
        assertNull(result.getCycles().get(0).getAverageScore());
        assertNull(result.getCycles().get(1).getAverageScoreDelta());
    }

    @Test
    void latestOnlyGradeLeavesHistoryBreakpointAndExplainsGap() {
        PerfAnalysisTrend result = PerfAnalysisTrendCalculator.calculate("CUR", "项目", List.of(
                cycle("PREV", false, AB, 2, 0, 2, 0, null),
                cycle("CUR", false, ABE, 2, 0, 2, 0, null)), List.of(
                grade("PREV", "A", 1), grade("PREV", "B", 1), grade("CUR", "A", 2)));

        assertTrue(result.isComparable());
        assertEquals(List.of("A", "B", "E"), result.getStructureGrades().stream()
                .map(PerfAnalysisTrend.GradeItem::getKey).toList());
        PerfAnalysisTrend.CyclePoint previous = result.getCycles().get(0);
        assertEquals(List.of("A", "B"), previous.getGrades().stream()
                .map(PerfAnalysisTrend.GradeValue::getKey).toList());
        PerfAnalysisTrend.CyclePoint current = result.getCycles().get(1);
        assertEquals("E", current.getGrades().get(2).getKey());
        assertEquals(0, current.getGrades().get(2).getCount());
        assertTrue(result.getStructureMessage().contains("新增"));
        assertTrue(result.getStructureMessage().contains("E·杰出"));
    }

    @Test
    void droppedGradeStaysInFrozenCycleButOutOfLegend() {
        PerfAnalysisTrend result = PerfAnalysisTrendCalculator.calculate("CUR", "项目", List.of(
                cycle("PREV", false, ABC, 3, 0, 3, 0, null),
                cycle("CUR", false, AB, 1, 0, 1, 0, null)), List.of(
                grade("PREV", "A", 1), grade("PREV", "B", 1), grade("PREV", "C", 1),
                grade("CUR", "A", 1)));

        assertTrue(result.isComparable());
        assertEquals(List.of("A", "B"), result.getStructureGrades().stream()
                .map(PerfAnalysisTrend.GradeItem::getKey).toList());
        PerfAnalysisTrend.CyclePoint previous = result.getCycles().get(0);
        assertEquals(List.of("A", "B", "C"), previous.getGrades().stream()
                .map(PerfAnalysisTrend.GradeValue::getKey).toList());
        assertEquals(1, previous.getGrades().get(2).getCount(), "被取消的旧档人数仍全量保留供悬停与钻取");
        assertTrue(result.getStructureMessage().contains("取消"));
        assertTrue(result.getStructureMessage().contains("C·合格"));
    }

    @Test
    void noGradeCycleInHistoryKeepsStructureChartWithBlankCycle() {
        PerfAnalysisTrend result = PerfAnalysisTrendCalculator.calculate("CUR", "项目", List.of(
                cycle("PREV", true, "", 2, 0, 0, 2, null),
                cycle("CUR", false, AB, 1, 0, 1, 0, null)), List.of(grade("CUR", "A", 1)));

        assertTrue(result.isComparable());
        assertEquals(List.of("A", "B"), result.getStructureGrades().stream()
                .map(PerfAnalysisTrend.GradeItem::getKey).toList());
        PerfAnalysisTrend.CyclePoint previous = result.getCycles().get(0);
        assertTrue(previous.isNoGrade());
        assertTrue(previous.getGrades().isEmpty());
        assertNull(previous.getGradedCount());
        assertTrue(result.getStructureMessage().contains("不定档"));
        assertTrue(result.getStructureMessage().contains("PREV"));
    }

    @Test
    void noGradeLatestCycleDisablesStructureButKeepsHistoryGradesAndAverages() {
        PerfAnalysisTrend result = PerfAnalysisTrendCalculator.calculate("CUR", "项目", List.of(
                cycle("PREV", false, AB, 1, 1, 1, 0, "90"),
                cycle("CUR", true, "", 2, 0, 0, 2, null)), List.of(grade("PREV", "A", 1)));

        assertFalse(result.isComparable());
        assertTrue(result.getStructureGrades().isEmpty());
        PerfAnalysisTrend.CyclePoint previous = result.getCycles().get(0);
        assertFalse(previous.getGrades().isEmpty(), "历史定档周期的完整档位不因最新周期不定档而丢弃");
        assertTrue(result.getStructureMessage().contains("最新周期为不定档"));
        assertEquals(new BigDecimal("90.0000"), previous.getAverageScore());
    }

    @Test
    void baselineIsLatestCycleEvenWhenEntryCycleIsOlder() {
        PerfAnalysisTrend result = PerfAnalysisTrendCalculator.calculate("C1", "项目", List.of(
                cycle("C1", false, AB, 2, 0, 2, 0, null),
                cycle("C2", false, ABE, 1, 0, 1, 0, null)), List.of(
                grade("C1", "A", 1), grade("C1", "B", 1), grade("C2", "A", 1)));

        assertTrue(result.isComparable());
        assertEquals(List.of("A", "B", "E"), result.getStructureGrades().stream()
                .map(PerfAnalysisTrend.GradeItem::getKey).toList(), "图例基准永远是最新周期，与入口周期无关");
        assertTrue(result.getCycles().get(0).isCurrent());
        assertFalse(result.getCycles().get(1).isCurrent());
        assertTrue(result.getStructureMessage().contains("新增"));
    }

    @Test
    void noGradeAndSingleCycleKeepValidEmptyStates() {
        PerfAnalysisTrend noGrade = PerfAnalysisTrendCalculator.calculate("CUR", "项目", List.of(
                cycle("CUR", true, "", 2, 0, 0, 2, null)), List.of());
        assertFalse(noGrade.isComparable());
        assertNull(noGrade.getCycles().get(0).getGradedCount());
        assertNull(noGrade.getCycles().get(0).getAverageScore());
        assertTrue(noGrade.getStructureMessage().contains("不定档"));

        PerfAnalysisTrend single = PerfAnalysisTrendCalculator.calculate("CUR", "项目", List.of(
                cycle("CUR", false, AB, 1, 1, 1, 0, "90")), List.of(grade("CUR", "A", 1)));
        assertTrue(single.isComparable());
        assertNull(single.getCycles().get(0).getParticipantDelta());
        assertNull(single.getCycles().get(0).getAverageScoreDelta());
    }

    @Test
    void realZeroScoreIsNotEmptyAndZeroGradeDenominatorReturnsNull() {
        PerfAnalysisTrend result = PerfAnalysisTrendCalculator.calculate("CUR", "项目", List.of(
                cycle("PREV", false, AB, 1, 1, 1, 0, "90"),
                cycle("CUR", false, AB, 1, 1, 0, 0, "0")), List.of(grade("PREV", "A", 1)));

        PerfAnalysisTrend.CyclePoint current = result.getCycles().get(1);
        assertEquals(new BigDecimal("0.0000"), current.getAverageScore());
        assertEquals(new BigDecimal("-90.0000"), current.getAverageScoreDelta());
        assertTrue(current.getGrades().stream().allMatch(grade -> grade.getPercentage() == null));
    }

    @Test
    void missingCurrentAndInconsistentGradeCountsFailFast() {
        assertThrows(RuntimeException.class, () -> PerfAnalysisTrendCalculator.calculate("MISSING", "项目",
                List.of(cycle("CUR", false, AB, 1, 1, 1, 0, "90")), List.of(grade("CUR", "A", 1))));
        assertThrows(RuntimeException.class, () -> PerfAnalysisTrendCalculator.calculate("CUR", "项目",
                List.of(cycle("CUR", false, AB, 1, 1, 1, 0, "90")), List.of()));
        assertThrows(RuntimeException.class, () -> PerfAnalysisTrendCalculator.calculate("CUR", "项目",
                List.of(cycle("CUR", false, AB, 1, 1, 1, 0, "90")), List.of(grade("CUR", "UNKNOWN", 1))));
    }

    private PerfAnalysisQueryRows.CycleAggregate cycle(String id, boolean noGrade, String gradeJson,
                                                         long participants, long scores, long graded,
                                                         long special, String scoreSum) {
        PerfAnalysisQueryRows.CycleAggregate row = new PerfAnalysisQueryRows.CycleAggregate();
        row.setCycleId(id);
        row.setCycleName(id);
        row.setProjectId("PROJECT");
        row.setBeginDate("20260101");
        row.setEndDate("20261231");
        row.setPublishTime("20270105120000");
        row.setNoGradeFlag(String.valueOf(noGrade));
        row.setGradeJson(gradeJson);
        row.setParticipantCount(participants);
        row.setScoreCount(scores);
        row.setGradedCount(graded);
        row.setSpecialCount(special);
        row.setScoreSum(scoreSum == null ? null : new BigDecimal(scoreSum));
        return row;
    }

    private PerfAnalysisQueryRows.CycleGradeCount grade(String cycleId, String grade, long count) {
        PerfAnalysisQueryRows.CycleGradeCount row = new PerfAnalysisQueryRows.CycleGradeCount();
        row.setCycleId(cycleId);
        row.setGrade(grade);
        row.setCount(count);
        return row;
    }
}
