package org.farm2.hr.service.impl;

import org.farm2.hr.dao.HrEmpLifecycleDao;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 单用户当前任职状态推导（v0.1.5 流程发起资格 SPI 的数据基础）：
 * 与批量 getCurrentStates 同口径（getActiveEvents + compareProgression），禁止另起炉灶。
 */
@ExtendWith(MockitoExtension.class)
class HrEmpLifecycleCurrentStatusTest {

    @Mock
    private HrEmpLifecycleDao hrEmpLifecycleDao;

    @InjectMocks
    private HrEmpLifecycleServiceImpl service;

    /** 构造 hr_emp_lifecycle 行（DataResult 走 Map→实体拷贝，键为大写字段名） */
    private Map<String, Object> eventRow(String event, String eventdate) {
        Map<String, Object> row = new HashMap<>();
        row.put("ID", "id-" + event + "-" + eventdate);
        row.put("USERKEY", "u1");
        row.put("EVENT", event);
        row.put("EVENTDATE", eventdate);
        row.put("STATE", "1");
        return row;
    }

    private void stubEvents(Map<String, Object>... rows) {
        when(hrEmpLifecycleDao.queryData(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new DataResult(new ArrayList<>(List.of(rows)), rows.length));
    }

    @Test
    void rehireSequenceCurrentlyResolvesAsLeaveByDesign() {
        //已知边界（挂账）：compareProgression 先比事件进展次序（离职3>入职1）、后比日期，
        //故"入职→离职→再入职"会被判成离职(3)，而非按日期取最新的再入职(1)。
        //当前业务由 onboard 兜底——员工已有生命周期事件即拒"重复入职（返聘暂未开放）"，
        //现网不会出现该序列。若将来开放返聘，须同时改造 compareProgression 与批量/单人两条口径。
        stubEvents(eventRow("1", "20250101"), eventRow("3", "20250601"), eventRow("1", "20260101"));
        assertEquals("3", service.getCurrentStatusCode("u1"));
    }

    @Test
    void regularizePicksRegularStatus() {
        //入职后转正：最新有效事件=转正(2)
        stubEvents(eventRow("1", "20250101"), eventRow("2", "20250301"));
        assertEquals("2", service.getCurrentStatusCode("u1"));
    }

    @Test
    void retireReturnsStatusCode4() {
        stubEvents(eventRow("1", "20240101"), eventRow("2", "20240401"), eventRow("4", "20260101"));
        assertEquals("4", service.getCurrentStatusCode("u1"));
    }

    @Test
    void sameDateEventsBreakTieByProgression() {
        //纠错/补录导致同日两条事件：次序高者胜（转正 2 > 入职 1），与批量 getCurrentStates 同口径
        stubEvents(eventRow("1", "20260101"), eventRow("2", "20260101"));
        assertEquals("2", service.getCurrentStatusCode("u1"));
    }

    @Test
    void noEventReturnsNullForInferenceFallback() {
        //无任何有效事件：返回 null，由 face 层继续走"当前主岗→正式推定/否则未入职"
        when(hrEmpLifecycleDao.queryData(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new DataResult(new ArrayList<>(), 0));
        assertNull(service.getCurrentStatusCode("u1"));
    }

    @Test
    void blankUserkeyReturnsNullWithoutTouchingDao() {
        assertNull(service.getCurrentStatusCode(null));
        assertNull(service.getCurrentStatusCode("  "));
        verifyNoInteractions(hrEmpLifecycleDao);
    }
}
