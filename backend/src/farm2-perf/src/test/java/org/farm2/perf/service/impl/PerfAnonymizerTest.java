package org.farm2.perf.service.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * F3-2a M3：匿名脱敏公共件单测（三面收口的行为底座：
 * CycleRuntimeDataProvider/PerfEtaskReconcileService/评分面 dynRows 与回显读面）。
 */
class PerfAnonymizerTest {

    @Test
    void raterKeyOrNull_anonymousRealRater_hidden() {
        assertNull(PerfAnonymizer.raterKeyOrNull("user001", "1"));
    }

    @Test
    void raterKeyOrNull_namedRealRater_kept() {
        assertEquals("user001", PerfAnonymizer.raterKeyOrNull("user001", "0"));
    }

    @Test
    void raterKeyOrNull_systemRater_neverAnonymized() {
        //系统票 NONE 是引擎投影身份而非真人，匿名单元也保留
        assertEquals("NONE", PerfAnonymizer.raterKeyOrNull("NONE", "1"));
        assertEquals("NONE", PerfAnonymizer.raterKeyOrNull("NONE", "0"));
    }

    @Test
    void raterKeyOrNull_blankFlagTreatedAsNamed() {
        assertEquals("user001", PerfAnonymizer.raterKeyOrNull("user001", null));
        assertEquals("user001", PerfAnonymizer.raterKeyOrNull("user001", ""));
    }

    @Test
    void displayName_anonymous_showsUnifiedLabel() {
        assertEquals("匿名评价人", PerfAnonymizer.displayName("张三丰", "user001", "1"));
    }

    @Test
    void displayName_named_prefersRealNameThenLoginKey() {
        assertEquals("张三丰", PerfAnonymizer.displayName("张三丰", "user001", "0"));
        assertEquals("user001", PerfAnonymizer.displayName(null, "user001", "0"));
        assertEquals("user001", PerfAnonymizer.displayName("  ", "user001", "0"));
    }
}
