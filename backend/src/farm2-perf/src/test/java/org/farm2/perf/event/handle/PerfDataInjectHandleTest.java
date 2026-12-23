package org.farm2.perf.event.handle;

import org.farm2.base.event.F2EAction;
import org.farm2.base.event.F2EObject;
import org.farm2.base.event.F2EParam;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.enums.F2EParamT;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfDataSourceEnum;
import org.farm2.perf.constant.PerfDataSubjectEnum;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.dto.data.PerfLineResult;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfPushLine;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.perf.service.PerfDataReceiveServiceInter;
import org.farm2.perf.service.impl.PerfRegisterLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F6-3 事件注入 Handle 单测：身份硬过滤、事件入口校验、SYSTEM 上下文、幂等批次号、异常不抛总线。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfDataInjectHandleTest {

    private static final String REG_KEY = "P-crm_amount-amount";

    @Mock
    private PerfRegisterLocator locator;
    @Mock
    private PerfDataReceiveServiceInter receiveService;

    private PerfDataInjectHandle handle;

    @BeforeEach
    void setUp() {
        handle = new PerfDataInjectHandle(locator, receiveService);
    }

    @AfterEach
    void clearSecurityContext() {
        //事件车道线程池复用，测试间不留 SYSTEM 上下文残余
        SecurityContextHolder.clearContext();
    }

    private F2Event injectEvent(String regKey, String subjectKey, String occurDate, String value) {
        F2EObject obj = new F2EObject(F2EObjectT.PERF_VALUE, subjectKey);
        F2EAction action = new F2EAction();
        action.setType(F2EActionT.INJECT);
        List<F2EParam> params = List.of(
                new F2EParam("regname", F2EParamT.TEXT, "CRM回款"),
                new F2EParam("regkey", F2EParamT.TEXT, regKey),
                new F2EParam("occur_date", F2EParamT.TEXT, occurDate),
                new F2EParam("subjectkey", F2EParamT.TEXT, subjectKey),
                new F2EParam("value", F2EParamT.TEXT, value));
        return new F2Event(obj, action, "CRM回款", "内容", params, null);
    }

    private PerfDataRegister boundRegister() {
        PerfDataRegister r = new PerfDataRegister();
        r.setId("reg1");
        r.setRegkey(REG_KEY);
        r.setEventkey("EVT_CRM");
        r.setState(PerfDataConstants.REG_STATE_ACTIVE);
        return r;
    }

    private PerfReceiveResult okResult() {
        PerfReceiveResult r = new PerfReceiveResult();
        r.setSuccess(1);
        r.setFail(0);
        r.setErrors(List.of());
        r.setLstate(PerfDataConstants.BATCH_LSTATE_ALL_SUCCESS);
        return r;
    }

    @Test
    void nonInjectIdentity_ignored() {
        F2EObject obj = new F2EObject(F2EObjectT.PERF_CYCLE, "c1");
        F2EAction action = new F2EAction();
        action.setType(F2EActionT.START);
        F2Event event = new F2Event(obj, action, "s", "c", List.of(), null);

        handle.handle(event);

        verify(receiveService, never()).receive(any());
        verify(locator, never()).locateEnabled(anyString());
    }

    @Test
    void validEvent_dispatchesWithSystemContextAndEventBatch() {
        when(locator.locateEnabled(REG_KEY)).thenReturn(boundRegister());
        when(receiveService.receive(any())).thenReturn(okResult());

        handle.handle(injectEvent(REG_KEY, "zhangsan", "20261116", "50"));

        ArgumentCaptor<PerfPushCommand> captor = ArgumentCaptor.forClass(PerfPushCommand.class);
        verify(receiveService).receive(captor.capture());
        PerfPushCommand cmd = captor.getValue();
        assertEquals(PerfDataSourceEnum.EVENT.getCode(), cmd.getSource());
        assertEquals("SYSTEM", cmd.getApiUser());
        assertTrue(cmd.getBatchId().startsWith("EVT-"), "事件批次号应 EVT- 前缀");
        assertEquals(1, cmd.getLines().size());
        assertEquals(REG_KEY, cmd.getLines().get(0).getRegKey());
        assertEquals("zhangsan", cmd.getLines().get(0).getSubjectKey());
        assertEquals("20261116", cmd.getLines().get(0).getOccurDate());
        assertEquals("50", cmd.getLines().get(0).getValue());
        assertEquals(1, cmd.getLines().get(0).getLineNo());
    }

    @Test
    void poolEmittedEvent_loggedButNeverConsumedAgain() {
        F2Event source = injectEvent(REG_KEY, "zhangsan", "20261116", "50");
        java.util.List<F2EParam> params = new java.util.ArrayList<>(source.getParams());
        params.add(new F2EParam(PerfDataConstants.EVENT_PARAM_POOL_EMITTED, F2EParamT.TEXT, "1"));
        F2Event emitted = new F2Event(source.getObj(), source.getAction(),
                source.getSubject(), source.getContent(), params, null);

        handle.handle(emitted);

        verify(receiveService, never()).receive(any());
        verify(locator, never()).locateEnabled(anyString());
    }

    @Test
    void registerMissing_droppedWithoutReceive() {
        when(locator.locateEnabled(anyString())).thenReturn(null);

        handle.handle(injectEvent(REG_KEY, "u1", "20261116", "1"));

        verify(receiveService, never()).receive(any());
    }

    @Test
    void registerWithoutEventBinding_rejected() {
        PerfDataRegister r = boundRegister();
        r.setEventkey(null);
        when(locator.locateEnabled(REG_KEY)).thenReturn(r);

        handle.handle(injectEvent(REG_KEY, "u1", "20261116", "1"));

        verify(receiveService, never()).receive(any());
    }

    @Test
    void incompleteParams_dropped() {
        handle.handle(injectEvent("", "u1", "20261116", "1"));

        verify(locator, never()).locateEnabled(anyString());
        verify(receiveService, never()).receive(any());
    }

    @Test
    void sameEventTwice_producesStableBatchId_forIdempotency() {
        when(locator.locateEnabled(REG_KEY)).thenReturn(boundRegister());
        when(receiveService.receive(any())).thenReturn(okResult());

        handle.handle(injectEvent(REG_KEY, "u1", "20261116", "10"));
        handle.handle(injectEvent(REG_KEY, "u1", "20261116", "10"));

        ArgumentCaptor<PerfPushCommand> captor = ArgumentCaptor.forClass(PerfPushCommand.class);
        verify(receiveService, org.mockito.Mockito.times(2)).receive(captor.capture());
        assertEquals(captor.getAllValues().get(0).getBatchId(),
                captor.getAllValues().get(1).getBatchId(), "同事件重放批次号必须稳定以命中幂等");
    }

    @Test
    void receiveThrows_swallowedNotRethrown() {
        when(locator.locateEnabled(REG_KEY)).thenReturn(boundRegister());
        when(receiveService.receive(any())).thenThrow(new RuntimeException("db down"));

        assertDoesNotThrow(() -> handle.handle(injectEvent(REG_KEY, "u1", "20261116", "1")));
    }

    @Test
    void lineLevelFailure_doesNotThrow() {
        PerfReceiveResult partial = new PerfReceiveResult();
        partial.setSuccess(0);
        partial.setFail(1);
        partial.setErrors(List.of(PerfLineResult.fail(1,
                org.farm2.perf.constant.PerfPushErrorCode.VALUE_OUT_OF_RANGE, null)));
        partial.setLstate(PerfDataConstants.BATCH_LSTATE_PARTIAL);
        when(locator.locateEnabled(REG_KEY)).thenReturn(boundRegister());
        when(receiveService.receive(any())).thenReturn(partial);

        assertDoesNotThrow(() -> handle.handle(injectEvent(REG_KEY, "u1", "20261116", "999")));
    }

    @Test
    void systemContext_installedDuringDispatch_andClearedAfter() {
        when(locator.locateEnabled(REG_KEY)).thenReturn(boundRegister());
        when(receiveService.receive(any())).thenAnswer(inv -> {
            //分发进行中：事件车道本无登录会话，接收链路骨架应看到合成的 SYSTEM 身份
            assertEquals(PerfProcessConstants.SYSTEM_LOGIN, FarmUserContextLoader.getCurrentUserKey());
            return okResult();
        });

        handle.handle(injectEvent(REG_KEY, "u1", "20261116", "1"));

        //分发结束：线程回归池前必须清掉安全上下文，否则后续事件继承 SYSTEM 身份
        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "事件车道线程复用，处理完必须清理 SecurityContext");
    }

    /*--------------------------------- 通用绑定路径 ---------------------------------*/

    private static final String ATTEND_IDENTITY = "USER.UPDATE";

    private F2Event boundEvent(String objectId, String actionTime, List<F2EParam> params) {
        F2EObject obj = new F2EObject(F2EObjectT.USER, objectId);
        F2EAction action = new F2EAction();
        action.setType(F2EActionT.UPDATE);
        action.setTime(actionTime);
        return new F2Event(obj, action, "考勤事件", "内容", params, null);
    }

    private PerfDataRegister boundByEventRegister() {
        PerfDataRegister r = new PerfDataRegister();
        r.setId("regE1");
        r.setRegkey("P-att-rate");
        r.setEventkey(ATTEND_IDENTITY);
        r.setSubjecttype(PerfDataSubjectEnum.PERSON.getCode());
        r.setValueparam("rate");
        r.setSubjectparam("loginname");
        r.setDateparam("statdate");
        r.setState(PerfDataConstants.REG_STATE_ACTIVE);
        return r;
    }

    @Test
    void boundEvent_mapsParamsAndDispatches() {
        when(locator.locateByEventKey(ATTEND_IDENTITY)).thenReturn(List.of(boundByEventRegister()));
        when(receiveService.receive(any())).thenReturn(okResult());
        List<F2EParam> params = List.of(
                new F2EParam("rate", F2EParamT.TEXT, "92.5"),
                new F2EParam("loginname", F2EParamT.TEXT, "zhangsan"),
                new F2EParam("statdate", F2EParamT.TEXT, "20261116120000"));

        handle.handle(boundEvent("evt-obj-1", "20261116120500", params));

        ArgumentCaptor<PerfPushCommand> captor = ArgumentCaptor.forClass(PerfPushCommand.class);
        verify(receiveService).receive(captor.capture());
        PerfPushCommand cmd = captor.getValue();
        assertEquals(PerfDataSourceEnum.EVENT.getCode(), cmd.getSource());
        assertEquals(1, cmd.getLines().size());
        var line = cmd.getLines().get(0);
        assertEquals("P-att-rate", line.getRegKey());
        assertEquals("zhangsan", line.getSubjectKey());
        assertEquals("20261116", line.getOccurDate(), "14 位日期参数取前 8 位");
        assertEquals("92.5", line.getValue());
        assertTrue(cmd.getBatchId().startsWith("EVT-"));
    }

    @Test
    void boundEvent_noBinding_ignored() {
        when(locator.locateByEventKey(anyString())).thenReturn(List.of());

        handle.handle(boundEvent("o1", "20261116120000", List.of()));

        verify(receiveService, never()).receive(any());
    }

    @Test
    void perfOwnIdentity_nonInject_hardFiltered() {
        F2EObject obj = new F2EObject(F2EObjectT.PERF_CYCLE, "c1");
        F2EAction action = new F2EAction();
        action.setType(F2EActionT.START);
        F2Event event = new F2Event(obj, action, "s", "c", List.of(), null);

        handle.handle(event);

        verify(locator, never()).locateByEventKey(anyString());
        verify(receiveService, never()).receive(any());
    }

    @Test
    void boundEvent_companyRegister_forcesNoneSubject() {
        PerfDataRegister company = boundByEventRegister();
        company.setSubjecttype(PerfDataSubjectEnum.COMPANY.getCode());
        company.setSubjectparam(null);
        when(locator.locateByEventKey(ATTEND_IDENTITY)).thenReturn(List.of(company));
        when(receiveService.receive(any())).thenReturn(okResult());
        List<F2EParam> params = List.of(
                new F2EParam("rate", F2EParamT.TEXT, "100"),
                new F2EParam("statdate", F2EParamT.TEXT, "20261116000000"));

        handle.handle(boundEvent("o1", "20261116120000", params));

        ArgumentCaptor<PerfPushCommand> captor = ArgumentCaptor.forClass(PerfPushCommand.class);
        verify(receiveService).receive(captor.capture());
        assertEquals(PerfDataConstants.COMPANY_SUBJECTKEY,
                captor.getValue().getLines().get(0).getSubjectKey());
    }

    @Test
    void boundEvent_blankDateParam_fallsBackToEventTime() {
        PerfDataRegister reg = boundByEventRegister();
        reg.setDateparam(null);
        when(locator.locateByEventKey(ATTEND_IDENTITY)).thenReturn(List.of(reg));
        when(receiveService.receive(any())).thenReturn(okResult());
        List<F2EParam> params = List.of(
                new F2EParam("rate", F2EParamT.TEXT, "90"),
                new F2EParam("loginname", F2EParamT.TEXT, "lisi"));

        handle.handle(boundEvent("o1", "20261117093000", params));

        ArgumentCaptor<PerfPushCommand> captor = ArgumentCaptor.forClass(PerfPushCommand.class);
        verify(receiveService).receive(captor.capture());
        assertEquals("20261117", captor.getValue().getLines().get(0).getOccurDate(),
                "DATEPARAM 缺省时取事件发生时间前 8 位");
    }

    @Test
    void boundEvent_missingValueParam_skipsLine() {
        PerfDataRegister reg = boundByEventRegister();
        when(locator.locateByEventKey(ATTEND_IDENTITY)).thenReturn(List.of(reg));
        //事件里没有 rate 参数
        List<F2EParam> params = List.of(
                new F2EParam("loginname", F2EParamT.TEXT, "wangwu"));

        handle.handle(boundEvent("o1", "20261116120000", params));

        verify(receiveService, never()).receive(any());
    }

    /*--------------------------------- 内置主体身份哨兵 ---------------------------------*/

    private List<F2EParam> rateOnlyParams() {
        return List.of(
                new F2EParam("rate", F2EParamT.TEXT, "90"),
                new F2EParam("statdate", F2EParamT.TEXT, "20261117000000"));
    }

    private PerfPushLine captureSingleLine() {
        ArgumentCaptor<PerfPushCommand> captor = ArgumentCaptor.forClass(PerfPushCommand.class);
        verify(receiveService).receive(captor.capture());
        return captor.getValue().getLines().get(0);
    }

    @Test
    void boundEvent_actionUserSentinent_usesActionOperator() {
        PerfDataRegister reg = boundByEventRegister();
        reg.setSubjectparam(PerfDataConstants.SUBJECT_SRC_ACTION_USER);
        when(locator.locateByEventKey(ATTEND_IDENTITY)).thenReturn(List.of(reg));
        when(receiveService.receive(any())).thenReturn(okResult());
        F2EObject obj = new F2EObject(F2EObjectT.USER, "evt-obj-1");
        F2EAction action = new F2EAction(F2EActionT.UPDATE, "operator01");
        action.setTime("20261117120000");

        handle.handle(new F2Event(obj, action, "考勤事件", "内容", rateOnlyParams(), null));

        assertEquals("operator01", captureSingleLine().getSubjectKey());
    }

    @Test
    void boundEvent_objectUserSentinent_usesObjectOwner_ignoringActionOperator() {
        PerfDataRegister reg = boundByEventRegister();
        reg.setSubjectparam(PerfDataConstants.SUBJECT_SRC_OBJECT_USER);
        when(locator.locateByEventKey(ATTEND_IDENTITY)).thenReturn(List.of(reg));
        when(receiveService.receive(any())).thenReturn(okResult());
        //对象显式带属主 owner01；动作操作人另为一人，证明取的是对象作者
        F2EObject obj = new F2EObject(F2EObjectT.USER, "evt-obj-1", "owner01");
        F2EAction action = new F2EAction(F2EActionT.UPDATE, "operator01");
        action.setTime("20261117120000");

        handle.handle(new F2Event(obj, action, "考勤事件", "内容", rateOnlyParams(), null));

        assertEquals("owner01", captureSingleLine().getSubjectKey());
    }

    @Test
    void boundEvent_objectIdSentinent_fallsBackToObjectId() {
        PerfDataRegister reg = boundByEventRegister();
        reg.setSubjectparam(PerfDataConstants.SUBJECT_SRC_OBJECT_ID);
        when(locator.locateByEventKey(ATTEND_IDENTITY)).thenReturn(List.of(reg));
        when(receiveService.receive(any())).thenReturn(okResult());

        handle.handle(boundEvent("evt-obj-9", "20261117120000", rateOnlyParams()));

        assertEquals("evt-obj-9", captureSingleLine().getSubjectKey());
    }

    @Test
    void boundEvent_anonymousActionUser_skipsLine() {
        PerfDataRegister reg = boundByEventRegister();
        reg.setSubjectparam(PerfDataConstants.SUBJECT_SRC_ACTION_USER);
        when(locator.locateByEventKey(ATTEND_IDENTITY)).thenReturn(List.of(reg));
        F2EObject obj = new F2EObject(F2EObjectT.USER, "evt-obj-1");
        //空串操作人 → F2EAction 归一成匿名账号 0:ANONYMOUS（定时任务/系统事件口径）
        F2EAction action = new F2EAction(F2EActionT.UPDATE, "");
        action.setTime("20261117120000");

        handle.handle(new F2Event(obj, action, "考勤事件", "内容", rateOnlyParams(), null));

        verify(receiveService, never()).receive(any());
    }

    @Test
    void boundEvent_objectOwnerAbsent_skipsLine() {
        PerfDataRegister reg = boundByEventRegister();
        reg.setSubjectparam(PerfDataConstants.SUBJECT_SRC_OBJECT_USER);
        when(locator.locateByEventKey(ATTEND_IDENTITY)).thenReturn(List.of(reg));
        //两参构造的对象不带属主，getObjUserKey()=null
        F2EObject obj = new F2EObject(F2EObjectT.USER, "evt-obj-1");
        F2EAction action = new F2EAction(F2EActionT.UPDATE, "operator01");
        action.setTime("20261117120000");

        handle.handle(new F2Event(obj, action, "考勤事件", "内容", rateOnlyParams(), null));

        verify(receiveService, never()).receive(any());
    }

    @Test
    void boundEvent_objectOwnerAnonymousLiteral_skipsLine() {
        PerfDataRegister reg = boundByEventRegister();
        reg.setSubjectparam(PerfDataConstants.SUBJECT_SRC_OBJECT_USER);
        when(locator.locateByEventKey(ATTEND_IDENTITY)).thenReturn(List.of(reg));
        //对象属主显式给匿名账号字面量（与 null 属主同效但走 validUserKey 的等值分支）
        F2EObject obj = new F2EObject(F2EObjectT.USER, "evt-obj-1", PerfDataConstants.ANONYMOUS_USER_KEY);
        F2EAction action = new F2EAction(F2EActionT.UPDATE, "operator01");
        action.setTime("20261117120000");

        handle.handle(new F2Event(obj, action, "考勤事件", "内容", rateOnlyParams(), null));

        verify(receiveService, never()).receive(any());
    }

    @Test
    void boundEvent_multipleRegisters_skipsAnonymousAndKeepsLineNoContinuous() {
        //注册行 A：取事件触发者，但操作人匿名 → 跳过；注册行 B：走 loginname 参数 → 存活
        PerfDataRegister anonReg = boundByEventRegister();
        anonReg.setId("regAnon");
        anonReg.setRegkey("P-att-anon");
        anonReg.setSubjectparam(PerfDataConstants.SUBJECT_SRC_ACTION_USER);
        PerfDataRegister normalReg = boundByEventRegister();
        normalReg.setId("regOk");
        normalReg.setRegkey("P-att-ok");
        when(locator.locateByEventKey(ATTEND_IDENTITY)).thenReturn(List.of(anonReg, normalReg));
        when(receiveService.receive(any())).thenReturn(okResult());
        List<F2EParam> params = List.of(
                new F2EParam("rate", F2EParamT.TEXT, "90"),
                new F2EParam("loginname", F2EParamT.TEXT, "zhangsan"),
                new F2EParam("statdate", F2EParamT.TEXT, "20261117000000"));
        F2EObject obj = new F2EObject(F2EObjectT.USER, "evt-obj-1");
        F2EAction action = new F2EAction(F2EActionT.UPDATE, ""); //空串操作人归一匿名
        action.setTime("20261117120000");

        handle.handle(new F2Event(obj, action, "考勤事件", "内容", params, null));

        ArgumentCaptor<PerfPushCommand> captor = ArgumentCaptor.forClass(PerfPushCommand.class);
        verify(receiveService, times(1)).receive(captor.capture());
        PerfPushCommand cmd = captor.getValue();
        assertEquals(1, cmd.getLines().size(), "匿名行跳过后只剩正常行，仍只发一个批次");
        PerfPushLine line = cmd.getLines().get(0);
        assertEquals(1, line.getLineNo(), "跳过行不占号，存活行 LINENO 从 1 连续");
        assertEquals("P-att-ok", line.getRegKey());
        assertEquals("zhangsan", line.getSubjectKey());
        assertTrue(cmd.getBatchId().startsWith("EVT-"), "多行共享事件批次号");
    }

    @Test
    void sentinelLiterals_lockedForCrossStackContract() {
        //前后端双份字面量靠契约 §八-7 与本测试锁死，后端改名即红，防静默漂移（审查 N1）
        assertEquals("__ACTION_USER__", PerfDataConstants.SUBJECT_SRC_ACTION_USER);
        assertEquals("__OBJECT_USER__", PerfDataConstants.SUBJECT_SRC_OBJECT_USER);
        assertEquals("__OBJECT_ID__", PerfDataConstants.SUBJECT_SRC_OBJECT_ID);
        assertEquals("0:ANONYMOUS", PerfDataConstants.ANONYMOUS_USER_KEY);
    }
}
