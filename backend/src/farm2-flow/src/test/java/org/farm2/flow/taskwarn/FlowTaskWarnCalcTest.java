package org.farm2.flow.taskwarn;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 任务预警纯计算（v0.18.0 SLA）：时刻换算/级别判定/剩余文案。
 */
class FlowTaskWarnCalcTest {

    private static final DateTimeFormatter T =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    @Test
    void plusSecondsCrossesDayMonthYear() {
        //跨日（23:59:59 + 37s）
        assertEquals("20261014000036", FlowTaskWarnCalc.plusSeconds("20261013235959", 37));
        //跨月
        assertEquals("20261101000001", FlowTaskWarnCalc.plusSeconds("20261031235959", 2));
        //跨年
        assertEquals("20270101000001", FlowTaskWarnCalc.plusSeconds("20261231235959", 2));
        //小数小时：0.01h = 36 秒（测试快进口径）
        assertEquals("20261013090036", FlowTaskWarnCalc.plusSeconds("20261013090000",
                FlowTaskWarnCalc.hoursToSeconds(0.01)));
    }

    @Test
    void decorateLevels() {
        String ctime = "20261013090000";
        LocalDateTime beforeWarn = LocalDateTime.parse("20261013091000", T);
        LocalDateTime atWarn = LocalDateTime.parse("20261013093000", T);
        LocalDateTime atDue = LocalDateTime.parse("20261013100000", T);
        //warn=0.5h due=1h
        assertEquals(FlowTaskWarnCalc.LEVEL_NORMAL,
                FlowTaskWarnCalc.decorate(ctime, 0.5, 1.0, beforeWarn).get("WARNLEVEL"));
        assertEquals(FlowTaskWarnCalc.LEVEL_WARN,
                FlowTaskWarnCalc.decorate(ctime, 0.5, 1.0, atWarn).get("WARNLEVEL"));
        assertEquals(FlowTaskWarnCalc.LEVEL_DUE,
                FlowTaskWarnCalc.decorate(ctime, 0.5, 1.0, atDue).get("WARNLEVEL"));
        //恰好压线算过点（isBefore 取反口径）
        assertEquals(FlowTaskWarnCalc.LEVEL_DUE,
                FlowTaskWarnCalc.decorate(ctime, 0.5, 1.0,
                        LocalDateTime.parse("20261013100000", T)).get("WARNLEVEL"));
    }

    @Test
    void decorateWarnOnlyAndUnconfigured() {
        String ctime = "20261013090000";
        LocalDateTime after = LocalDateTime.parse("20261013100000", T);
        //仅 warn 档：只给级别，无 DEADLINE/REMAINTEXT
        Map<String, String> warnOnly = FlowTaskWarnCalc.decorate(ctime, 1.0, null, after);
        assertEquals(FlowTaskWarnCalc.LEVEL_WARN, warnOnly.get("WARNLEVEL"));
        assertFalse(warnOnly.containsKey("DEADLINE"));
        assertFalse(warnOnly.containsKey("REMAINTEXT"));
        //未配置/入参异常：空 Map（调用方不加字段）
        assertTrue(FlowTaskWarnCalc.decorate(ctime, null, null, after).isEmpty());
        assertTrue(FlowTaskWarnCalc.decorate(ctime, 0d, 0d, after).isEmpty());
        assertTrue(FlowTaskWarnCalc.decorate(null, 1.0, 2.0, after).isEmpty());
        assertTrue(FlowTaskWarnCalc.decorate("2026101309000", 1.0, 2.0, after).isEmpty());
    }

    @Test
    void remainTextFormats() {
        LocalDateTime now = LocalDateTime.parse("20261013120000", T);
        //分钟（不足 1 小时；0 分钟保底 1）
        assertEquals("剩30分钟", FlowTaskWarnCalc.remainText(now,
                LocalDateTime.parse("20261013123000", T)));
        assertEquals("剩1分钟", FlowTaskWarnCalc.remainText(now,
                LocalDateTime.parse("20261013120000", T)));
        //小时
        assertEquals("剩5小时", FlowTaskWarnCalc.remainText(now,
                LocalDateTime.parse("20261013170000", T)));
        //天（整/带小时）
        assertEquals("剩2天", FlowTaskWarnCalc.remainText(now,
                LocalDateTime.parse("20261015120000", T)));
        assertEquals("剩1天3小时", FlowTaskWarnCalc.remainText(now,
                LocalDateTime.parse("20261014150000", T)));
        //超期
        assertEquals("已超期1天", FlowTaskWarnCalc.remainText(now,
                LocalDateTime.parse("20261012120000", T)));
        assertEquals("已超期20分钟", FlowTaskWarnCalc.remainText(now,
                LocalDateTime.parse("20261013114000", T)));
    }
}
