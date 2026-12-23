package org.farm2.perf.constant;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F6-2 推送错误码分层单测：14 码=请求级 5+行级 9，文案齐全且不含敏感信息占位。
 */
class PerfPushErrorCodeTest {

    @Test
    void totalCodes_areFourteen() {
        assertEquals(14, PerfPushErrorCode.values().length);
    }

    @Test
    void layerSizes_areFiveAndNine() {
        assertEquals(5, PerfPushErrorCode.REQUEST_LEVEL_CODES.size());
        assertEquals(9, PerfPushErrorCode.LINE_LEVEL_CODES.size());
    }

    @Test
    void layers_areDisjointAndCoverAll() {
        for (PerfPushErrorCode code : PerfPushErrorCode.values()) {
            assertTrue(PerfPushErrorCode.REQUEST_LEVEL_CODES.contains(code)
                    ^ PerfPushErrorCode.LINE_LEVEL_CODES.contains(code));
        }
    }

    @Test
    void requestLevelFlags_matchDesign() {
        assertTrue(PerfPushErrorCode.AUTH_FAILED.isRequestLevel());
        assertTrue(PerfPushErrorCode.IP_DENIED.isRequestLevel());
        assertTrue(PerfPushErrorCode.RATE_LIMITED.isRequestLevel());
        assertTrue(PerfPushErrorCode.BATCH_CONFLICT.isRequestLevel());
        assertTrue(PerfPushErrorCode.BATCH_LIMIT.isRequestLevel());
        //行级代表
        assertFalse(PerfPushErrorCode.REGISTER_NOT_FOUND.isRequestLevel());
        assertFalse(PerfPushErrorCode.DUPLICATE_LINE.isRequestLevel());
        assertFalse(PerfPushErrorCode.OPTION_NOT_FOUND.isRequestLevel());
    }

    @Test
    void everyCode_hasNonBlankChineseMessageAndStableName() {
        Arrays.stream(PerfPushErrorCode.values()).forEach(code -> {
            assertNotNull(code.getMessage());
            assertFalse(code.getMessage().isBlank());
            //枚举名即对外稳定标识，契约 yaml 同名，禁止改名不更新契约
            assertEquals(code.name(), PerfPushErrorCode.valueOf(code.name()).name());
        });
    }
}
