package org.farm2.hr.service.impl;

import org.farm2.hr.dao.HrEmpLifecycleDao;
import org.farm2.hr.dto.HrLifeEventMonthCountDto;
import org.farm2.hr.dto.HrLifeTrendPointDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 门户驾驶舱生命周期聚合（v0.19 F2③）：区间事件计数合并离职 3+4；
 * 近 6 月趋势缺月补 0、按自然月升序、非法区间拦截。
 */
@ExtendWith(MockitoExtension.class)
class HrEmpLifecyclePortalStatTest {

    @Mock
    private HrEmpLifecycleDao hrEmpLifecycleDao;

    @InjectMocks
    private HrEmpLifecycleServiceImpl service;

    private static Map<String, Object> row(String key, Object event, Object cnt) {
        Map<String, Object> m = new HashMap<>();
        m.put("EVENT", event);
        m.put("MON", key);
        m.put("CNT", cnt);
        m.put("ENTRY_CNT", cnt);
        m.put("LEAVE_CNT", cnt);
        return m;
    }

    @Test
    void countLifeEventsMergesLeaveAndRetire() {
        //入职 3、转正 1、离职 1、退休 2 → leave 合并为 3
        when(hrEmpLifecycleDao.countEventsByRange("20261001", "20261014")).thenReturn(List.of(
                row(null, "1", 3L), row(null, "2", 1L),
                row(null, "3", 1L), row(null, "4", 2L)));

        HrLifeEventMonthCountDto dto = service.countLifeEventsByRange("20261001", "20261014");
        assertEquals(3, dto.getEntry());
        assertEquals(1, dto.getRegular());
        assertEquals(3, dto.getLeave());
    }

    @Test
    void countLifeEventsEmptyRangeIsZeros() {
        when(hrEmpLifecycleDao.countEventsByRange("20261001", "20261014")).thenReturn(List.of());
        HrLifeEventMonthCountDto dto = service.countLifeEventsByRange("20261001", "20261014");
        assertEquals(0, dto.getEntry() + dto.getRegular() + dto.getLeave());
    }

    @Test
    void monthlyTrendFillsMissingMonthsInOrder() {
        //区间 2026-05 ~ 2026-10 共 6 个月；SQL 只回有事件的 05/07/10 三月，06/08/09 补 0
        Map<String, Object> may = new HashMap<>();
        may.put("MON", "202605");
        may.put("ENTRY_CNT", 2L);
        may.put("LEAVE_CNT", 1L);
        Map<String, Object> jul = new HashMap<>();
        jul.put("MON", "202607");
        jul.put("ENTRY_CNT", 3L);
        jul.put("LEAVE_CNT", 0L);
        Map<String, Object> oct = new HashMap<>();
        oct.put("MON", "202610");
        oct.put("ENTRY_CNT", 1L);
        oct.put("LEAVE_CNT", 2L);
        when(hrEmpLifecycleDao.monthlyEntryLeave("20260501", "20261014"))
                .thenReturn(List.of(oct, may, jul));//故意乱序，服务端按历元重排

        List<HrLifeTrendPointDto> points = service.listMonthlyEntryLeaveTrend("20260501", "20261014");

        assertEquals(6, points.size());
        assertEquals(List.of("202605", "202606", "202607", "202608", "202609", "202610"),
                points.stream().map(HrLifeTrendPointDto::getMonth).toList());
        assertEquals(2, points.get(0).getEntry());
        assertEquals(1, points.get(0).getLeave());
        assertEquals(0, points.get(1).getEntry());//缺月补 0
        assertEquals(3, points.get(2).getEntry());
        assertEquals(0, points.get(2).getLeave());
        assertEquals(1, points.get(5).getEntry());
        assertEquals(2, points.get(5).getLeave());
        verify(hrEmpLifecycleDao).monthlyEntryLeave("20260501", "20261014");
    }

    @Test
    void monthlyTrendCrossesYearWithZeroFill() {
        //跨年区间 2026-11 ~ 2027-02 零事件：4 个自然月补 0 且正确进位（11→12→01→02）
        when(hrEmpLifecycleDao.monthlyEntryLeave("20261101", "20270214"))
                .thenReturn(List.of());

        List<HrLifeTrendPointDto> points =
                service.listMonthlyEntryLeaveTrend("20261101", "20270214");

        assertEquals(List.of("202611", "202612", "202701", "202702"),
                points.stream().map(HrLifeTrendPointDto::getMonth).toList());
        assertTrue(points.stream().allMatch(p -> p.getEntry() == 0 && p.getLeave() == 0));
    }

    @Test
    void monthlyTrendRejectsIllegalRange() {
        assertThrows(RuntimeException.class,
                () -> service.listMonthlyEntryLeaveTrend("2026", "20261014"));
        assertThrows(RuntimeException.class,
                () -> service.listMonthlyEntryLeaveTrend("20261001", "20260531"));
    }
}
