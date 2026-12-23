package org.farm2.perf.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F6-2 注册 key 生成器单测：前缀映射、拼接形态、字符规整与稳定性。
 */
class PerfRegKeyUtilsTest {

    @Test
    void build_personOrgCompanyPrefixes() {
        assertEquals("P-i011-value", PerfRegKeyUtils.build("1", "i011", "value"));
        assertEquals("O-i003-v005", PerfRegKeyUtils.build("2", "i003", "v005"));
        assertEquals("C-cmp_idx-ok", PerfRegKeyUtils.build("3", "cmp_idx", "ok"));
    }

    @Test
    void build_isStableForSameCoordinate() {
        //坐标不可变，同坐标反复生成必须同值（幂等/回填可比的基础）
        String k1 = PerfRegKeyUtils.build("1", "i011", "value");
        String k2 = PerfRegKeyUtils.build("1", "i011", "value");
        assertEquals(k1, k2);
    }

    @Test
    void build_sanitizesIllegalCharacters() {
        //白名单外字符替换为下划线，保证 key 可用于 URL/Excel/HTTP
        String key = PerfRegKeyUtils.build("1", "i 01/1", "v@lue");
        assertEquals("P-i_01_1-v_lue", key);
        //中划线与点保留
        assertEquals("P-a.b-c.d", PerfRegKeyUtils.build("1", "a.b", "c.d"));
    }

    @Test
    void build_blankCoordinate_throws() {
        assertThrows(IllegalArgumentException.class, () -> PerfRegKeyUtils.build("1", "", "v"));
        assertThrows(IllegalArgumentException.class, () -> PerfRegKeyUtils.build("1", "i", null));
    }

    @Test
    void subjectPrefix_illegalType_throws() {
        assertThrows(IllegalArgumentException.class, () -> PerfRegKeyUtils.subjectPrefix("9"));
    }

    @Test
    void build_containsOnlySafeChars() {
        String key = PerfRegKeyUtils.build("2", "ind_key.1", "val-x.2");
        assertTrue(key.matches("[POC]-[A-Za-z0-9_.-]+-[A-Za-z0-9_.-]+"));
    }
}
