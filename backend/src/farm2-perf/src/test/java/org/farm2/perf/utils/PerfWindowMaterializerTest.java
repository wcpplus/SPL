package org.farm2.perf.utils;

import org.farm2.perf.utils.PerfWindowMaterializer.MaterializedWindow;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 窗口物化（P4-F1-4）：D=周期截止日，起 000000/止 235959。
 */
class PerfWindowMaterializerTest {

    @Test
    void normalOffsets() {
        MaterializedWindow w = PerfWindowMaterializer.materialize(
                "20261130", "{\"start\":\"D-5\",\"end\":\"D+10\"}");
        assertEquals("20261125000000", w.winBegin());
        assertEquals("20261210235959", w.winEnd());
    }

    @Test
    void sameDayD0() {
        MaterializedWindow w = PerfWindowMaterializer.materialize(
                "20261231", "{\"start\":\"D+0\",\"end\":\"D+0\"}");
        assertEquals("20261231000000", w.winBegin());
        assertEquals("20261231235959", w.winEnd());
    }

    @Test
    void blankWindJsonReturnsNull() {
        assertNull(PerfWindowMaterializer.materialize("20261130", null));
        assertNull(PerfWindowMaterializer.materialize("20261130", "  "));
    }

    @Test
    void startAfterEndRejected() {
        RuntimeException ex = assertThrows(RuntimeException.class, () -> PerfWindowMaterializer.materialize(
                "20261130", "{\"start\":\"D+3\",\"end\":\"D-1\"}"));
        assertEquals(true, ex.getMessage().contains("起偏移不能晚于止偏移"));
    }

    @Test
    void offsetBoundaries() {
        //界内 ±3650 合法（跨 10 年含闰日，期望用 java.time 推导避免手算错）
        java.time.LocalDate base = java.time.LocalDate.of(2026, 1, 1);
        String fmt = "yyyyMMdd";
        MaterializedWindow w = PerfWindowMaterializer.materialize(
                "20260101", "{\"start\":\"D-3650\",\"end\":\"D+3650\"}");
        assertEquals(base.minusDays(3650).format(java.time.format.DateTimeFormatter.ofPattern(fmt)) + "000000",
                w.winBegin());
        assertEquals(base.plusDays(3650).format(java.time.format.DateTimeFormatter.ofPattern(fmt)) + "235959",
                w.winEnd());
    }

    @Test
    void offsetOutOfBoundRejected() {
        assertThrows(RuntimeException.class, () -> PerfWindowMaterializer.materialize(
                "20261130", "{\"start\":\"D-5\",\"end\":\"D+3651\"}"));
        //超长串（曾被无界正则放行，撑爆 varchar(14) 或裸 NumberFormatException）
        assertThrows(RuntimeException.class, () -> PerfWindowMaterializer.materialize(
                "20261130", "{\"start\":\"D-5\",\"end\":\"D+99999999999\"}"));
        assertThrows(RuntimeException.class, () -> PerfWindowMaterializer.parseOffset("D+99999"));
    }

    @Test
    void strictDateRejectsInvalidDay() {
        //SMART 解析曾把 20260230 静默回退 2/28；STRICT 必须拒绝
        assertThrows(RuntimeException.class, () -> PerfWindowMaterializer.materialize(
                "20260230", "{\"start\":\"D+0\",\"end\":\"D+0\"}"));
        assertThrows(RuntimeException.class, () -> PerfWindowMaterializer.materialize(
                "20230229", "{\"start\":\"D+0\",\"end\":\"D+0\"}"));
    }

    @Test
    void trimTolerated() {
        MaterializedWindow w = PerfWindowMaterializer.materialize(
                "20261130", "{\"start\":\" D-5 \",\"end\":\" D+0 \"}");
        assertEquals("20261125000000", w.winBegin());
    }

    @Test
    void badJsonAndBadShapeAndBadDate() {
        assertThrows(RuntimeException.class, () ->
                PerfWindowMaterializer.materialize("20261130", "not-json"));
        assertThrows(RuntimeException.class, () ->
                PerfWindowMaterializer.materialize("20261130", "{\"start\":\"X-5\",\"end\":\"D+1\"}"));
        assertThrows(RuntimeException.class, () ->
                PerfWindowMaterializer.materialize("20261130", "{\"end\":\"D+1\"}"));
        assertThrows(RuntimeException.class, () ->
                PerfWindowMaterializer.materialize("2026-13-01", "{\"start\":\"D+0\",\"end\":\"D+0\"}"));
    }
}
