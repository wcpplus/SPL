package org.farm2.hr.service.impl;

import org.farm2.openplatform.support.TpTimes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 企微 exception_type 文案 → 本地异常码的映射口径
 * <p>
 * TpTimes 属 farm2-openplatform，该模块未配置测试基建，故在依赖它的 farm2-hr 侧验证。
 * 重点：企微对缺卡的班次会返回"未打卡"占位记录，其 checkin_time 就等于 sch_checkin_time，
 * 必须先落缺卡码(4)，否则会被时间比较误判成正常或迟到。
 */
class WecomExceptionTypeTest {

    /** 排班应打卡时间（Unix 秒，仅用于时间比较） */
    private static final long SCH = 1793840400L;

    @Test
    void unsignedPlaceholderMapsToMissingCard() {
        //时间与排班完全相同：不能判成迟到/正常
        assertEquals("4", TpTimes.toExceptionTypeFromWecom("未打卡", "1", SCH, SCH));
        assertEquals("4", TpTimes.toExceptionTypeFromWecom("未打卡", "2", SCH, SCH));
        //多异常组合仍以缺卡为准
        assertEquals("4", TpTimes.toExceptionTypeFromWecom("时间异常;未打卡", "2", SCH, SCH));
    }

    @Test
    void unsignedDetection() {
        assertTrue(TpTimes.isWecomUnsigned("未打卡"));
        assertTrue(TpTimes.isWecomUnsigned("时间异常;未打卡"));
        assertFalse(TpTimes.isWecomUnsigned("时间异常; 地点异常"));
        assertFalse(TpTimes.isWecomUnsigned(null));
        assertFalse(TpTimes.isWecomUnsigned(""));
    }

    @Test
    void lateAndEarlyByScheduleCompare() {
        assertEquals("2", TpTimes.toExceptionTypeFromWecom("时间异常", "1", SCH + 600, SCH));
        assertEquals("3", TpTimes.toExceptionTypeFromWecom("时间异常", "2", SCH - 600, SCH));
    }

    @Test
    void outsideAndNormal() {
        assertEquals("5", TpTimes.toExceptionTypeFromWecom("地点异常", "3", SCH, SCH));
        assertEquals("7", TpTimes.toExceptionTypeFromWecom("旷工", "1", SCH, SCH));
        assertEquals("1", TpTimes.toExceptionTypeFromWecom(null, "1", SCH, SCH));
        assertEquals("1", TpTimes.toExceptionTypeFromWecom("", "1", SCH, SCH));
    }
}
