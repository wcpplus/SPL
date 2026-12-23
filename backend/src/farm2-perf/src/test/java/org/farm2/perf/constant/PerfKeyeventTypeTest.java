package org.farm2.perf.constant;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F4 关键事件类型枚举单测：五值口径、默认极性、大写正则+枚举双校验。
 * 公式侧 has_event 为大小写敏感精确匹配，非法码必须在服务层被拦下。
 */
class PerfKeyeventTypeTest {

    @Test
    void all_fiveValuesInDeclaredOrder_noneFirst() {
        List<PerfKeyeventType> all = PerfKeyeventType.all();
        assertEquals(5, all.size());
        assertEquals(PerfKeyeventType.NONE, all.get(0));
        assertEquals(List.of(
                PerfKeyeventType.NONE,
                PerfKeyeventType.PRAISE,
                PerfKeyeventType.RESCUE,
                PerfKeyeventType.COMPLAINT,
                PerfKeyeventType.PUNISH), all);
    }

    @Test
    void defaultPolarity_noneManual_twoPositiveTwoNegative() {
        assertNull(PerfKeyeventType.NONE.getDefaultPolarity(), "NONE 极性必须登记时手选");
        assertEquals("1", PerfKeyeventType.PRAISE.getDefaultPolarity());
        assertEquals("1", PerfKeyeventType.RESCUE.getDefaultPolarity());
        assertEquals("2", PerfKeyeventType.COMPLAINT.getDefaultPolarity());
        assertEquals("2", PerfKeyeventType.PUNISH.getDefaultPolarity());
    }

    @Test
    void codeAndLabel_presentForAll() {
        for (PerfKeyeventType type : PerfKeyeventType.values()) {
            assertFalse(type.getCode().isBlank(), "码不能为空: " + type);
            assertFalse(type.getLabel().isBlank(), "中文名不能为空: " + type);
            assertTrue(PerfKeyeventType.CODE_PATTERN.matcher(type.getCode()).matches(),
                    "枚举码自身必须符合大写正则: " + type.getCode());
        }
    }

    @Test
    void isValidCode_acceptsFivePublishedCodes() {
        for (PerfKeyeventType type : PerfKeyeventType.values()) {
            assertTrue(PerfKeyeventType.isValidCode(type.getCode()));
        }
    }

    @Test
    void isValidCode_rejectsLowercaseAndMalformedAndNull() {
        assertFalse(PerfKeyeventType.isValidCode("praise"));
        assertFalse(PerfKeyeventType.isValidCode("PRAISE "));
        assertFalse(PerfKeyeventType.isValidCode("1PRAISE"));
        assertFalse(PerfKeyeventType.isValidCode("HAS-EVENT"));
        assertFalse(PerfKeyeventType.isValidCode(null));
        assertFalse(PerfKeyeventType.isValidCode(""));
        //32 字符上限：首字母 +31 个合法字符
        assertFalse(PerfKeyeventType.isValidCode("A12345678901234567890123456789012"));
    }

    @Test
    void isValidCode_rejectsWellformedButUnpublishedCode() {
        //正则合规但没发版进枚举的码，isValidCode 必须 false（保公式世界与字典双轨一致）
        assertFalse(PerfKeyeventType.isValidCode("LATE"));
        assertNull(PerfKeyeventType.ofOrNull("LATE"));
    }

    @Test
    void ofOrNull_returnsEnumOrNull() {
        assertEquals(PerfKeyeventType.PUNISH, PerfKeyeventType.ofOrNull("PUNISH"));
        assertNull(PerfKeyeventType.ofOrNull(null));
        assertNull(PerfKeyeventType.ofOrNull("unknown"));
    }
}
