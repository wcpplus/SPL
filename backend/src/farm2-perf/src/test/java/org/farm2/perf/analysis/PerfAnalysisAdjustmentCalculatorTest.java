package org.farm2.perf.analysis;

import org.farm2.perf.analysis.dto.PerfAnalysisAdjustment;
import org.farm2.perf.analysis.dto.PerfAnalysisQueryRows;
import org.farm2.perf.analysis.utils.PerfAnalysisAdjustmentCalculator;
import org.farm2.perf.engine.model.grade.GradeEnvelope;
import org.farm2.perf.service.impl.GradeTreeParser;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PerfAnalysisAdjustmentCalculatorTest {
    private static final GradeEnvelope ENVELOPE = GradeTreeParser.parse("""
            {"grades":[{"key":"B","name":"良好","sort":2},{"key":"A","name":"优秀","sort":1},
              {"key":"NONE","name":"自定义NONE档","sort":3}]}
            """);

    @Test
    void threeScopesSharePopulationButKeepTheirOwnNetDirections() {
        List<PerfAnalysisQueryRows.AdjustmentFact> facts = List.of(
                fact("NONE", "B", "A", 1),
                fact("A", "B", "A", 1),
                fact(null, null, "A", 1),
                fact("A", null, null, 1),
                fact("NONE", "NONE", "NONE", 2));

        PerfAnalysisAdjustment result = PerfAnalysisAdjustmentCalculator.calculate(facts, ENVELOPE);

        assertEquals(6, result.getParticipantCount());
        assertView(result.getFull(), 3, 1, 0, 1, 1, 3);
        assertView(result.getCalibration(), 3, 1, 1, 0, 1, 3);
        assertView(result.getAppeal(), 3, 2, 0, 1, 0, 3);
        assertEquals("UNCHANGED", PerfAnalysisAdjustmentCalculator.direction("A", "A", ENVELOPE));
        assertEquals("ENTER_GRADE", PerfAnalysisAdjustmentCalculator.direction(null, "A", ENVELOPE));
        assertEquals("EXIT_GRADE", PerfAnalysisAdjustmentCalculator.direction("A", null, ENVELOPE));
        assertEquals("UP", PerfAnalysisAdjustmentCalculator.direction("NONE", "A", ENVELOPE));

        PerfAnalysisAdjustment.Row fullNone = result.getFull().getRows().stream()
                .filter(row -> "NONE".equals(row.getFrom().getKey())).findFirst().orElseThrow();
        PerfAnalysisAdjustment.Cell fullNoneA = fullNone.getCells().stream()
                .filter(cell -> "A".equals(cell.getTo().getKey())).findFirst().orElseThrow();
        assertEquals(1, fullNoneA.getCount());
        assertEquals(new BigDecimal("33.3333"), fullNoneA.getPercentage());
    }

    @Test
    void fullNetCanBeUnchangedWhileBothStagesReallyChanged() {
        PerfAnalysisAdjustment result = PerfAnalysisAdjustmentCalculator.calculate(
                List.of(fact("B", "A", "B", 2)), ENVELOPE);

        assertView(result.getFull(), 0, 0, 0, 0, 0, 2);
        assertView(result.getCalibration(), 2, 2, 0, 0, 0, 0);
        assertView(result.getAppeal(), 2, 0, 2, 0, 0, 0);
        PerfAnalysisAdjustment.Row row = result.getFull().getRows().get(0);
        assertEquals(2, row.getTotalCount());
        assertEquals(new BigDecimal("100.0000"), row.getCells().stream()
                .filter(cell -> "B".equals(cell.getTo().getKey())).findFirst().orElseThrow().getPercentage());
    }

    @Test
    void ungradedUsesDedicatedFlagAndRealNoneStaysNormalGrade() {
        PerfAnalysisAdjustment result = PerfAnalysisAdjustmentCalculator.calculate(
                List.of(fact("NONE", null, "NONE", 1)), ENVELOPE);

        assertTrue(result.getCalibration().getColumns().stream().anyMatch(column -> column.isUngraded()));
        PerfAnalysisAdjustment.Row row = result.getCalibration().getRows().get(0);
        assertEquals("NONE", row.getFrom().getKey());
        assertFalse(row.getFrom().isUngraded());
        assertTrue(row.getCells().stream().filter(cell -> cell.getTo().isUngraded())
                .allMatch(cell -> cell.getTo().getKey() == null));
    }

    @Test
    void emptyAndUnknownGradeAreExplicit() {
        PerfAnalysisAdjustment empty = PerfAnalysisAdjustmentCalculator.calculate(List.of(), ENVELOPE);
        assertEquals(0, empty.getParticipantCount());
        assertEquals(3, empty.getFull().getColumns().size());
        assertTrue(empty.getFull().getRows().isEmpty());
        assertThrows(RuntimeException.class, () -> PerfAnalysisAdjustmentCalculator.calculate(
                List.of(fact("UNKNOWN", "A", "A", 1)), ENVELOPE));
    }

    private void assertView(PerfAnalysisAdjustment.View view, long change, long up, long down,
                            long enter, long exit, long unchanged) {
        assertEquals(change, view.getChangeCount());
        assertEquals(up, view.getUpCount());
        assertEquals(down, view.getDownCount());
        assertEquals(enter, view.getEnterGradeCount());
        assertEquals(exit, view.getExitGradeCount());
        assertEquals(unchanged, view.getUnchangedCount());
        assertEquals(change + unchanged, view.getParticipantCount());
    }

    private PerfAnalysisQueryRows.AdjustmentFact fact(
            String baseline, String calibration, String finalGrade, long count) {
        PerfAnalysisQueryRows.AdjustmentFact fact = new PerfAnalysisQueryRows.AdjustmentFact();
        fact.setBaselineGrade(baseline);
        fact.setCalibrationGrade(calibration);
        fact.setFinalGrade(finalGrade);
        fact.setCount(count);
        return fact;
    }
}
