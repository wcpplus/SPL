package org.farm2.perf.engine.score;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TraceTextsTest {

    @Test
    void weightedExpressionWithoutParticipantsShowsZeroDenominator() {
        assertEquals("() ÷ (0)", TraceTexts.weightedExpr(List.of(), null));
    }
}
