package org.farm2.hr.service.impl;

import org.farm2.hr.dao.HrEmpLifecycleDao;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.time.FarmTimeTool;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * getTenureText（v0.18.0 门户头卡数据源）：按最近一次有效入职计算；无入职返回 null。
 * 期望值直接用 HrDates.tenureText(入职日, 今天) 同源构造，避免对"今天"硬编码。
 */
@ExtendWith(MockitoExtension.class)
class HrEmpLifecycleGetTenureTextTest {

    @Mock
    private HrEmpLifecycleDao hrEmpLifecycleDao;
    //其余依赖 getTenureText 不接触（@InjectMocks 不注入即为 null，不触发）
    @InjectMocks
    private HrEmpLifecycleServiceImpl service;

    private static DataResult rows(Map<String, Object>... maps) {
        return new DataResult(List.of(maps), maps.length);
    }

    /** 有效生命周期事件行（DataResult 大写列名口径） */
    private static Map<String, Object> ev(String code, String date) {
        return Map.of("USERKEY", "u1", "EVENT", code, "EVENTDATE", date, "STATE", "1");
    }

    private static String today() {
        return FarmTimeTool.getTimeDate14().substring(0, 8);
    }

    @Test
    void noLifecycleRowsReturnsNull() {
        when(hrEmpLifecycleDao.queryData(any())).thenReturn(rows());
        assertNull(service.getTenureText("u1"));
    }

    @Test
    void noOnboardEventReturnsNull() {
        //只有转正/离职事件，无入职锚点
        when(hrEmpLifecycleDao.queryData(any())).thenReturn(rows(ev("2", "20240601"), ev("3", "20261001")));
        assertNull(service.getTenureText("u1"));
    }

    @Test
    void tenureFromOnboardEventDate() {
        when(hrEmpLifecycleDao.queryData(any())).thenReturn(rows(ev("1", "20230101"), ev("2", "20240601")));
        assertEquals(HrDates.tenureText("20230101", today()), service.getTenureText("u1"));
    }

    @Test
    void latestOnboardWins() {
        //返聘开放后会存在多条入职（当前业务不允许，口径先按"最近一次"实现）
        when(hrEmpLifecycleDao.queryData(any()))
                .thenReturn(rows(ev("1", "20230101"), ev("3", "20240101"), ev("1", "20240301")));
        assertEquals(HrDates.tenureText("20240301", today()), service.getTenureText("u1"));
    }

    @Test
    void departedEmployeeTenureFrozenAtLeaveDate() {
        //连续司龄：已离职，司龄停算在离职日，不随今天虚增（审查修复 L1）
        when(hrEmpLifecycleDao.queryData(any()))
                .thenReturn(rows(ev("1", "20230101"), ev("3", "20240115")));
        assertEquals(HrDates.tenureText("20230101", "20240115"), service.getTenureText("u1"));
    }

    @Test
    void retiredEmployeeTenureFrozenAtRetireDate() {
        //退休（EVENT=4）同样停算
        when(hrEmpLifecycleDao.queryData(any()))
                .thenReturn(rows(ev("1", "20200101"), ev("2", "20200701"), ev("4", "20250930")));
        assertEquals(HrDates.tenureText("20200101", "20250930"), service.getTenureText("u1"));
    }

    @Test
    void departureBeforeOnboardIgnored() {
        //异常数据防御：离职事件早于最近入职（理论不该出现），按在职口径算到今天
        when(hrEmpLifecycleDao.queryData(any()))
                .thenReturn(rows(ev("3", "20230101"), ev("1", "20240301")));
        assertEquals(HrDates.tenureText("20240301", today()), service.getTenureText("u1"));
    }
}
