package org.farm2.perf.constant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 来源枚举单测：1HTTP/2Excel/3事件为 F6-2 三入口，4 手工录入为测试造数通道，
 * 批次装配非法码必拦。
 */
class PerfDataSourceEnumTest {

    @Test
    void codes_matchPublishedValues() {
        assertEquals("1", PerfDataSourceEnum.HTTP.getCode());
        assertEquals("2", PerfDataSourceEnum.EXCEL.getCode());
        assertEquals("3", PerfDataSourceEnum.EVENT.getCode());
        assertEquals("4", PerfDataSourceEnum.MANUAL.getCode());
    }

    @Test
    void isValidCode_acceptsFourPublishedCodes() {
        assertTrue(PerfDataSourceEnum.isValidCode("1"));
        assertTrue(PerfDataSourceEnum.isValidCode("2"));
        assertTrue(PerfDataSourceEnum.isValidCode("3"));
        assertTrue(PerfDataSourceEnum.isValidCode("4"));
    }

    @Test
    void isValidCode_rejectsMalformedAndNull() {
        assertFalse(PerfDataSourceEnum.isValidCode("0"));
        assertFalse(PerfDataSourceEnum.isValidCode("5"));
        assertFalse(PerfDataSourceEnum.isValidCode(null));
    }

    @Test
    void of_returnsEnumOrThrows() {
        assertEquals(PerfDataSourceEnum.EXCEL, PerfDataSourceEnum.of("2"));
        assertEquals(PerfDataSourceEnum.MANUAL, PerfDataSourceEnum.of("4"));
        assertThrows(IllegalArgumentException.class, () -> PerfDataSourceEnum.of("9"));
    }
}
