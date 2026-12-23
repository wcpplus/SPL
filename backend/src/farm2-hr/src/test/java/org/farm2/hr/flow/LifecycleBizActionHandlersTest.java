package org.farm2.hr.flow;

import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionResult;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.dto.LifecycleLeaveDto;
import org.farm2.hr.dto.LifecycleOnboardDto;
import org.farm2.hr.dto.LifecycleRegularizeDto;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.hr.service.HrPositionServiceInter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 员工生命周期业务动作测试（入职/转正/离职/退休）：
 * 参数装配、编码→岗位/机构解析、重入跳过、日期口径。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class LifecycleBizActionHandlersTest {

    @Mock private HrEmpLifecycleServiceInter lifecycleService;
    @Mock private HrPositionServiceInter positionService;

    private static final String NOTE = "流程自动办理，实例:ins1";

    private FlowBizActionContext context(Map<String, Object> params) {
        return new FlowBizActionContext("ins1", "FLOW", "op1",
                params, "job:1", List.of());
    }

    private HrEmpLifecycle savedEvent(String id) {
        HrEmpLifecycle e = new HrEmpLifecycle();
        e.setId(id);
        return e;
    }

    private HrPosition position(String id, String code, String orgid) {
        HrPosition p = new HrPosition();
        p.setId(id);
        p.setCode(code);
        p.setOrgid(orgid);
        return p;
    }

    //---------------- 入职 ----------------

    @Test
    void onboardWithPositionResolvesCodeAndOrg() {
        HrOnboardBizActionHandler handler = new HrOnboardBizActionHandler(lifecycleService, positionService);
        when(positionService.getByCode("P001")).thenReturn(position("pos1", "P001", "org1"));
        when(lifecycleService.findActiveEvent("u1", "1")).thenReturn(null);
        when(lifecycleService.onboard(org.mockito.ArgumentMatchers.any()))
                .thenReturn(savedEvent("ev1"));

        Map<String, Object> params = new HashMap<>(Map.of(
                "userkey", "u1", "eventdate", "20261010"));
        params.put("positioncode", "P001");
        FlowBizActionResult result = handler.execute(context(params));

        ArgumentCaptor<LifecycleOnboardDto> captor = ArgumentCaptor.forClass(LifecycleOnboardDto.class);
        verify(lifecycleService).onboard(captor.capture());
        LifecycleOnboardDto dto = captor.getValue();
        assertEquals("u1", dto.getUserkey());
        assertEquals("pos1", dto.getPositionid());
        assertEquals("org1", dto.getOrgid());
        assertEquals("20261010", dto.getEventdate());
        assertEquals("1", dto.getChangetype());
        assertEquals(NOTE, dto.getNote());
        assertTrue(result.getContextUpdates().get("HR_ONBOARD.eventId").equals("ev1"));
    }

    @Test
    void onboardWithoutPositionUsesOrgParam() {
        HrOnboardBizActionHandler handler = new HrOnboardBizActionHandler(lifecycleService, positionService);
        when(lifecycleService.findActiveEvent("u1", "1")).thenReturn(null);
        when(lifecycleService.onboard(org.mockito.ArgumentMatchers.any()))
                .thenReturn(savedEvent("ev1"));

        Map<String, Object> params = new HashMap<>(Map.of(
                "userkey", "u1", "eventdate", "20261010", "orgid", "org9"));
        handler.execute(context(params));

        ArgumentCaptor<LifecycleOnboardDto> captor = ArgumentCaptor.forClass(LifecycleOnboardDto.class);
        verify(lifecycleService).onboard(captor.capture());
        assertNull(captor.getValue().getPositionid());
        assertEquals("org9", captor.getValue().getOrgid());
    }

    @Test
    void onboardNeitherPositionNorOrgFails() {
        HrOnboardBizActionHandler handler = new HrOnboardBizActionHandler(lifecycleService, positionService);
        when(lifecycleService.findActiveEvent("u1", "1")).thenReturn(null);
        Map<String, Object> params = new HashMap<>(Map.of("userkey", "u1"));
        params.put("eventdate", null);
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> handler.execute(context(params)));
        assertTrue(e.getMessage().contains("岗位或入职机构"));
        verify(lifecycleService, never()).onboard(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void onboardPositionOrgMismatchFails() {
        HrOnboardBizActionHandler handler = new HrOnboardBizActionHandler(lifecycleService, positionService);
        when(positionService.getByCode("P001")).thenReturn(position("pos1", "P001", "org1"));
        when(lifecycleService.findActiveEvent("u1", "1")).thenReturn(null);
        Map<String, Object> params = new HashMap<>(Map.of(
                "userkey", "u1", "eventdate", "20261010", "orgid", "orgOther"));
        params.put("positioncode", "P001");
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> handler.execute(context(params)));
        assertTrue(e.getMessage().contains("入职机构与岗位所属机构不一致"));
    }

    @Test
    void onboardBadPositionCodeFails() {
        HrOnboardBizActionHandler handler = new HrOnboardBizActionHandler(lifecycleService, positionService);
        when(positionService.getByCode("GHOST")).thenReturn(null);
        when(lifecycleService.findActiveEvent("u1", "1")).thenReturn(null);
        Map<String, Object> params = new HashMap<>(Map.of("userkey", "u1"));
        params.put("eventdate", null);
        params.put("positioncode", "GHOST");
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> handler.execute(context(params)));
        assertTrue(e.getMessage().contains("岗位编码不存在"));
    }

    //---------------- 转正/离职/退休 ----------------

    @Test
    void regularizeSuccess() {
        HrRegularizeBizActionHandler handler = new HrRegularizeBizActionHandler(lifecycleService);
        when(lifecycleService.findActiveEvent("u1", "2")).thenReturn(null);
        when(lifecycleService.regularize(org.mockito.ArgumentMatchers.any())).thenReturn(savedEvent("ev"));

        Map<String, Object> params = new HashMap<>(Map.of("userkey", "u1"));
        params.put("eventdate", "");
        handler.execute(context(params));

        ArgumentCaptor<LifecycleRegularizeDto> captor = ArgumentCaptor.forClass(LifecycleRegularizeDto.class);
        verify(lifecycleService).regularize(captor.capture());
        //空日期→当天（8 位数字）
        assertTrue(captor.getValue().getEventdate().matches("^\\d{8}$"));
        assertEquals(NOTE, captor.getValue().getNote());
    }

    @Test
    void leaveSuccessUsesEvent3() {
        HrLeaveBizActionHandler handler = new HrLeaveBizActionHandler(lifecycleService);
        when(lifecycleService.findActiveEvent("u1", "3")).thenReturn(null);
        when(lifecycleService.leave(org.mockito.ArgumentMatchers.any())).thenReturn(savedEvent("ev"));
        Map<String, Object> params = new HashMap<>(Map.of("userkey", "u1"));
        params.put("eventdate", null);
        handler.execute(context(params));
        ArgumentCaptor<LifecycleLeaveDto> captor = ArgumentCaptor.forClass(LifecycleLeaveDto.class);
        verify(lifecycleService).leave(captor.capture());
        assertEquals("3", captor.getValue().getEvent());
    }

    @Test
    void retireSuccessUsesEvent4() {
        HrRetireBizActionHandler handler = new HrRetireBizActionHandler(lifecycleService);
        when(lifecycleService.findActiveEvent("u1", "4")).thenReturn(null);
        when(lifecycleService.leave(org.mockito.ArgumentMatchers.any())).thenReturn(savedEvent("ev"));
        Map<String, Object> params = new HashMap<>(Map.of("userkey", "u1"));
        params.put("eventdate", null);
        handler.execute(context(params));
        ArgumentCaptor<LifecycleLeaveDto> captor = ArgumentCaptor.forClass(LifecycleLeaveDto.class);
        verify(lifecycleService).leave(captor.capture());
        assertEquals("4", captor.getValue().getEvent());
    }

    //---------------- 重入 / 日期 ----------------

    @Test
    void reentryMatchingEventSkipsAction() {
        HrRegularizeBizActionHandler handler = new HrRegularizeBizActionHandler(lifecycleService);
        HrEmpLifecycle existing = savedEvent("ev-old");
        existing.setEvent("2");
        existing.setEventdate("20261010");
        existing.setNote(NOTE);
        when(lifecycleService.findActiveEvent("u1", "2")).thenReturn(existing);
        Map<String, Object> params = new HashMap<>(Map.of(
                "userkey", "u1", "eventdate", "20261010"));
        FlowBizActionResult result = handler.execute(context(params));
        assertTrue(result.getMessage().contains("跳过重入"));
        verify(lifecycleService, never()).regularize(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void reentryDifferentDateFails() {
        HrRegularizeBizActionHandler handler = new HrRegularizeBizActionHandler(lifecycleService);
        HrEmpLifecycle existing = savedEvent("ev-old");
        existing.setEvent("2");
        existing.setEventdate("20260101");
        existing.setNote(NOTE);
        when(lifecycleService.findActiveEvent("u1", "2")).thenReturn(existing);
        Map<String, Object> params = new HashMap<>(Map.of(
                "userkey", "u1", "eventdate", "20261010"));
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> handler.execute(context(params)));
        assertTrue(e.getMessage().contains("不能重复办理"));
        verify(lifecycleService, never()).regularize(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void invalidDateFormatFails() {
        HrRegularizeBizActionHandler handler = new HrRegularizeBizActionHandler(lifecycleService);
        Map<String, Object> params = new HashMap<>(Map.of(
                "userkey", "u1", "eventdate", "2026-10-10"));
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> handler.execute(context(params)));
        assertTrue(e.getMessage().contains("格式非法"));
    }

    @Test
    void nonCalendarDateFails() {
        HrRegularizeBizActionHandler handler = new HrRegularizeBizActionHandler(lifecycleService);
        Map<String, Object> params = new HashMap<>(Map.of(
                "userkey", "u1", "eventdate", "20261340"));
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> handler.execute(context(params)));
        assertTrue(e.getMessage().contains("不是有效日历日"));
    }
}
