package org.farm2.perf.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 双期限截止时刻黄金例（P5-R2a，详设 §6.3）。
 * 日历锚点：2026-11-23=周一、11-27=周五、11-28=周六、11-29=周日、11-30=周一、12-07=周一。
 * 工作日跳历口径由 PerfWorkdayTool 保证，本类只钉“开始时刻→当日 23:59:59”的组装。
 */
class PerfPublicityDeadlineToolTest {

    @Test
    void zeroDays_endsAtSameDay235959() {
        //0 天=开始当天截止（工作日开始）
        assertEquals("20261127235959",
                PerfPublicityDeadlineTool.endOfDayAfterWorkdays("20261127101500", 0));
        //0 步不跳周末，周末开始也落当天
        assertEquals("20261128235959",
                PerfPublicityDeadlineTool.endOfDayAfterWorkdays("20261128090000", 0));
    }

    @Test
    void oneWorkday_fromFridayLandsOnMonday() {
        //周五 +1：跳过周六日，落周一
        assertEquals("20261130235959",
                PerfPublicityDeadlineTool.endOfDayAfterWorkdays("20261127101500", 1));
    }

    @Test
    void oneWorkday_fromSaturdayAlsoLandsOnMonday() {
        //周末基准日的非 0 步每一跳都落工作日
        assertEquals("20261130235959",
                PerfPublicityDeadlineTool.endOfDayAfterWorkdays("20261128090000", 1));
    }

    @Test
    void differingDays_produceIndependentDeadlines() {
        //同一开始时刻，公示 5 个工作日、申诉 10 个工作日，分别冻结互不影响
        String begin = "20261123093000";
        assertEquals("20261130235959",
                PerfPublicityDeadlineTool.endOfDayAfterWorkdays(begin, 5));
        assertEquals("20261207235959",
                PerfPublicityDeadlineTool.endOfDayAfterWorkdays(begin, 10));
    }

    @Test
    void illegalBegin_throwsWithChineseMessage() {
        assertThrows(IllegalArgumentException.class,
                () -> PerfPublicityDeadlineTool.endOfDayAfterWorkdays(null, 1));
        assertThrows(IllegalArgumentException.class,
                () -> PerfPublicityDeadlineTool.endOfDayAfterWorkdays("202611", 1));
    }
}
