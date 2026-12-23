package org.farm2.perf.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F5 催办配置 WARNJSON 解析/装配单点测试（D-78）。
 * 口径 B：NULL/空/0/坏数据=不催（返 null），显式正整数才催；坏 JSON 容错不抛异常。
 */
class PerfWarnJsonToolTest {

    @Test
    void parse_nullOrBlank_returnsNull() {
        assertNull(PerfWarnJsonTool.parseRemindDays(null));
        assertNull(PerfWarnJsonTool.parseRemindDays(""));
        assertNull(PerfWarnJsonTool.parseRemindDays("   "));
    }

    @Test
    void parse_emptyObjectOrMissingKey_returnsNull() {
        assertNull(PerfWarnJsonTool.parseRemindDays("{}"));
        assertNull(PerfWarnJsonTool.parseRemindDays("{\"other\":1}"));
    }

    @Test
    void parse_zeroOrNegative_returnsNull() {
        assertNull(PerfWarnJsonTool.parseRemindDays("{\"windowRemindDays\":0}"));
        assertNull(PerfWarnJsonTool.parseRemindDays("{\"windowRemindDays\":-3}"));
        assertNull(PerfWarnJsonTool.parseRemindDays("{\"windowRemindDays\":null}"));
    }

    @Test
    void parse_positiveDays_returnsValue() {
        assertEquals(2, PerfWarnJsonTool.parseRemindDays("{\"windowRemindDays\":2}"));
        assertEquals(30, PerfWarnJsonTool.parseRemindDays("  {\"windowRemindDays\":30}  "));
    }

    @Test
    void parse_brokenJson_toleratedAsUnconfigured() {
        //坏配置绝不能炸扫描车道，按未配置处理，下轮配置修好自然恢复
        assertNull(PerfWarnJsonTool.parseRemindDays("不是JSON"));
        assertNull(PerfWarnJsonTool.parseRemindDays("{windowRemindDays:"));
    }

    @Test
    void toWarnJson_nullOrNonPositive_returnsNull() {
        assertNull(PerfWarnJsonTool.toWarnJson(null));
        assertNull(PerfWarnJsonTool.toWarnJson(0));
        assertNull(PerfWarnJsonTool.toWarnJson(-1));
    }

    @Test
    void toWarnJson_thenParse_roundTrips() {
        String json = PerfWarnJsonTool.toWarnJson(5);
        assertEquals(5, PerfWarnJsonTool.parseRemindDays(json));
    }

    @Test
    void decide_nullInput_keepsExistingValue() {
        //三 PUT 口防回翻：本次请求没带字段=保留库内现值，绝不能清空
        PerfWarnJsonTool.WarnjsonDecision d = PerfWarnJsonTool.decide(null, "{\"windowRemindDays\":3}");
        assertEquals(PerfWarnJsonTool.DecisionKind.KEEP, d.kind());
        assertEquals("{\"windowRemindDays\":3}", d.warnjson());
        assertFalse(d.isClear());
    }

    @Test
    void decide_zeroOrNegative_clears() {
        assertEquals(PerfWarnJsonTool.DecisionKind.CLEAR, PerfWarnJsonTool.decide(0, "x").kind());
        assertEquals(PerfWarnJsonTool.DecisionKind.CLEAR, PerfWarnJsonTool.decide(-2, "x").kind());
        assertNull(PerfWarnJsonTool.decide(0, "x").warnjson());
        assertTrue(PerfWarnJsonTool.decide(0, "x").isClear());
    }

    @Test
    void decide_positive_writesJson() {
        PerfWarnJsonTool.WarnjsonDecision d = PerfWarnJsonTool.decide(7, null);
        assertEquals(PerfWarnJsonTool.DecisionKind.WRITE, d.kind());
        assertEquals(7, PerfWarnJsonTool.parseRemindDays(d.warnjson()));
    }

    @Test
    void decide_overLimit_throws() {
        assertThrows(IllegalArgumentException.class,
                () -> PerfWarnJsonTool.decide(366, null));
    }
}
