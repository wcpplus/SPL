package org.farm2.perf.constant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F6 数据池三主体枚举单测：编码口径与注册行/池行 DDL 注释一致，非法码保存路径必拦。
 */
class PerfDataSubjectEnumTest {

    @Test
    void codes_matchDdlComment() {
        assertEquals("1", PerfDataSubjectEnum.PERSON.getCode());
        assertEquals("2", PerfDataSubjectEnum.ORG.getCode());
        assertEquals("3", PerfDataSubjectEnum.COMPANY.getCode());
        //公司级主体键哨兵
        assertEquals("NONE", PerfDataConstants.COMPANY_SUBJECTKEY);
    }

    @Test
    void isValidCode_acceptsThreePublishedCodes() {
        assertTrue(PerfDataSubjectEnum.isValidCode("1"));
        assertTrue(PerfDataSubjectEnum.isValidCode("2"));
        assertTrue(PerfDataSubjectEnum.isValidCode("3"));
    }

    @Test
    void isValidCode_rejectsMalformedAndNull() {
        assertFalse(PerfDataSubjectEnum.isValidCode("0"));
        assertFalse(PerfDataSubjectEnum.isValidCode("4"));
        assertFalse(PerfDataSubjectEnum.isValidCode("PERSON"));
        assertFalse(PerfDataSubjectEnum.isValidCode(null));
    }

    @Test
    void of_returnsEnumOrThrows() {
        assertEquals(PerfDataSubjectEnum.COMPANY, PerfDataSubjectEnum.of("3"));
        assertThrows(IllegalArgumentException.class, () -> PerfDataSubjectEnum.of("9"));
    }
}
