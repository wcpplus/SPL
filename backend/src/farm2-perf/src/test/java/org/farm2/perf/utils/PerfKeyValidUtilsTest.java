package org.farm2.perf.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PerfKeyValidUtils：五类公式 key 的格式+黑名单、TAGKEY 只校格式（豁免黑名单）。
 *
 * @author farm2-perf
 */
class PerfKeyValidUtilsTest {

    @Test
    void validKeyFormats() {
        assertTrue(PerfKeyValidUtils.isValidKeyFormat("sales2026"));
        assertTrue(PerfKeyValidUtils.isValidKeyFormat("sales_amount"));
        //R27：公式 key 统一小写，大写不再合法
        assertFalse(PerfKeyValidUtils.isValidKeyFormat("Sales_Amount"));
        assertTrue(PerfKeyValidUtils.isValidKeyFormat("a1"));
        //R28 短码（类型字母+3 位顺序号）合法
        assertTrue(PerfKeyValidUtils.isValidKeyFormat("g001"));
        assertTrue(PerfKeyValidUtils.isValidKeyFormat("u001"));
        assertTrue(PerfKeyValidUtils.isValidKeyFormat("i001"));
        assertTrue(PerfKeyValidUtils.isValidKeyFormat("v001"));
        //长 key（PROKEY/INDKEY 自动生成器产 20 位前缀码，共享 Pattern 保持 2~64）
        assertTrue(PerfKeyValidUtils.isValidKeyFormat("a".repeat(16)));
        assertTrue(PerfKeyValidUtils.isValidKeyFormat("pro_0123456789abcdef"));
        assertTrue(PerfKeyValidUtils.isValidKeyFormat("a".repeat(64)));
    }

    @Test
    void shortKeyCap16OnlyForGroupAndUnit() {
        //R28 短码上限 16 只落 GRPKEY/UNITKEY（validateShortKey）；共享公式 key 不受限
        assertDoesNotThrow(() -> PerfKeyValidUtils.validateShortKey("g001", "分组标识"));
        assertDoesNotThrow(() -> PerfKeyValidUtils.validateShortKey("a".repeat(16), "单元标识"));
        assertThrows(RuntimeException.class, () -> PerfKeyValidUtils.validateShortKey("a".repeat(17), "单元标识"));
        assertThrows(RuntimeException.class, () -> PerfKeyValidUtils.validateShortKey("total", "分组标识"));
        //同 key 走共享公式口径（PROKEY/INDKEY）则 17 位合法
        assertDoesNotThrow(() -> PerfKeyValidUtils.validateFormulaKey("a".repeat(17), "项目key"));
    }

    @Test
    void invalidKeyFormats() {
        assertFalse(PerfKeyValidUtils.isValidKeyFormat(null));
        assertFalse(PerfKeyValidUtils.isValidKeyFormat(""));
        assertFalse(PerfKeyValidUtils.isValidKeyFormat("1abc"));
        assertFalse(PerfKeyValidUtils.isValidKeyFormat("_abc"));
        assertFalse(PerfKeyValidUtils.isValidKeyFormat("a"));
        assertFalse(PerfKeyValidUtils.isValidKeyFormat("a-b"));
        assertFalse(PerfKeyValidUtils.isValidKeyFormat("销售"));
        //65 位超界（共享公式 key 上限 64）
        assertFalse(PerfKeyValidUtils.isValidKeyFormat("a".repeat(65)));
    }

    @Test
    void reservedWordsCaseInsensitive() {
        assertTrue(PerfKeyValidUtils.isReserved("TOTAL"));
        assertTrue(PerfKeyValidUtils.isReserved("total"));
        assertTrue(PerfKeyValidUtils.isReserved("Sum"));
        assertTrue(PerfKeyValidUtils.isReserved("param"));
        assertTrue(PerfKeyValidUtils.isReserved("CASE_RANGE"));
        assertTrue(PerfKeyValidUtils.isReserved("count_ratio"));
        assertTrue(PerfKeyValidUtils.isReserved("TARGETVAL"));
        assertFalse(PerfKeyValidUtils.isReserved("salesTotal"));
        assertFalse(PerfKeyValidUtils.isReserved("summery"));
        assertFalse(PerfKeyValidUtils.isReserved(null));
    }

    @Test
    void validateFormulaKeyThrows() {
        assertThrows(RuntimeException.class, () -> PerfKeyValidUtils.validateFormulaKey("1bad", "指标key"));
        assertThrows(RuntimeException.class, () -> PerfKeyValidUtils.validateFormulaKey("TOTAL", "指标key"));
        assertThrows(RuntimeException.class, () -> PerfKeyValidUtils.validateFormulaKey("Sales_2026", "指标key"));
        assertDoesNotThrow(() -> PerfKeyValidUtils.validateFormulaKey("sales2026", "指标key"));
    }

    @Test
    void validateTagKeyOnlyChecksFormat() {
        //小写开头才合法
        assertThrows(RuntimeException.class, () -> PerfKeyValidUtils.validateTagKey("Sales"));
        assertThrows(RuntimeException.class, () -> PerfKeyValidUtils.validateTagKey("1sales"));
        assertDoesNotThrow(() -> PerfKeyValidUtils.validateTagKey("sales_2026"));
        //豁免黑名单：保留词也可作标签key（标签不进公式）
        assertDoesNotThrow(() -> PerfKeyValidUtils.validateTagKey("total"));
    }
}
