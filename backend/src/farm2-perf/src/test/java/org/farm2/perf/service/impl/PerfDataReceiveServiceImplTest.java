package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfDataSourceEnum;
import org.farm2.perf.constant.PerfPushErrorCode;
import org.farm2.perf.dao.PerfDataBatchDao;
import org.farm2.perf.dao.PerfDataValueDao;
import org.farm2.perf.domain.PerfDataBatch;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.dto.data.PerfLineResult;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfPushLine;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.perf.exception.PerfPushRequestException;
import org.farm2.perf.event.PerfEventEmitter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DuplicateKeyException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F6-2 接收中枢单测：批次三态、幂等重放/冲突、行号规范化、500 上限、回调隔离与落账口径。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfDataReceiveServiceImplTest {

    @Mock
    private PerfDataBatchDao batchDao;
    @Mock
    private PerfDataValueDao valueDao;
    @Mock
    private PerfDataLineProcessor lineProcessor;
    @Mock
    private PerfValueInjectCallback injectCallback;
    @Mock
    private PerfRegisterLocator locator;
    @Mock
    private PerfEventEmitter eventEmitter;

    private PerfDataReceiveServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PerfDataReceiveServiceImpl(batchDao, valueDao, lineProcessor, injectCallback, locator, eventEmitter);
        when(batchDao.findByBatchId(any())).thenReturn(null);
    }

    /*--------------------------------- 批次三态 ---------------------------------*/

    @Test
    void allSuccess_lstateOneAndBatchPersisted() {
        when(lineProcessor.process(any(), any(), anyInt()))
                .thenAnswer(inv -> PerfLineResult.ok(inv.getArgument(2), "v" + inv.getArgument(2)));
        PerfPushCommand cmd = command("b1", lines(3));

        PerfReceiveResult result = service.receive(cmd);

        assertEquals(3, result.getTotal());
        assertEquals(3, result.getSuccess());
        assertEquals(0, result.getFail());
        assertTrue(result.allSuccess());
        assertFalse(result.isReplayed());
        assertEquals(PerfDataConstants.BATCH_LSTATE_ALL_SUCCESS, result.getLstate());
        assertTrue(result.getErrors().isEmpty());

        PerfDataBatch batch = captureBatch();
        assertEquals(3, batch.getTotal());
        assertEquals(3, batch.getSuccess());
        assertEquals(0, batch.getFail());
        assertEquals(PerfDataConstants.BATCH_LSTATE_ALL_SUCCESS, batch.getLstate());
        assertEquals(64, batch.getBodyhash().length());
        assertEquals("api001", batch.getApicuser());
        verify(injectCallback).afterValuesCommitted(eq(cmd), any());
    }

    @Test
    void partialFailure_lstateTwoWithErrors() {
        when(lineProcessor.process(any(), any(), anyInt())).thenAnswer(inv -> {
            int lineNo = inv.getArgument(2);
            return lineNo == 2 ? PerfLineResult.fail(lineNo, PerfPushErrorCode.VALUE_OUT_OF_RANGE, null)
                    : PerfLineResult.ok(lineNo, "v" + lineNo);
        });

        PerfReceiveResult result = service.receive(command("b2", lines(3)));

        assertEquals(2, result.getSuccess());
        assertEquals(1, result.getFail());
        assertEquals(PerfDataConstants.BATCH_LSTATE_PARTIAL, result.getLstate());
        assertEquals(1, result.getErrors().size());
        assertEquals(PerfPushErrorCode.VALUE_OUT_OF_RANGE.name(), result.getErrors().get(0).getErrorCode());
    }

    @Test
    void partialSuccess_emitsOnlyRealSuccessfulLinesAfterBatchPersisted() {
        PerfPushCommand cmd = command("b-event", lines(3));
        when(lineProcessor.process(any(), any(), anyInt())).thenAnswer(inv -> {
            int lineNo = inv.getArgument(2);
            return lineNo == 3 ? PerfLineResult.fail(lineNo, PerfPushErrorCode.VALUE_OUT_OF_RANGE, null)
                    : PerfLineResult.ok(lineNo, "v" + lineNo);
        });
        PerfDataRegister register = new PerfDataRegister();
        register.setRegname("CRM回款");
        when(locator.locateEnabled(anyString())).thenReturn(register);

        service.receive(cmd);

        verify(eventEmitter).emitValueInject(eq(cmd.getLines().get(0)), eq("CRM回款"));
        verify(eventEmitter).emitValueInject(eq(cmd.getLines().get(1)), eq("CRM回款"));
        verify(eventEmitter, never()).emitValueInject(eq(cmd.getLines().get(2)), anyString());
        //事件必须排在批次台账落库之后，避免监听方查到“已通知但无批次”的半截状态。
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(batchDao, eventEmitter);
        order.verify(batchDao).insert(any());
        order.verify(eventEmitter, org.mockito.Mockito.times(2)).emitValueInject(any(), anyString());
    }

    @Test
    void allFailed_zeroRowsPersisted_lstateStillTwo() {
        when(lineProcessor.process(any(), any(), anyInt()))
                .thenAnswer(inv -> PerfLineResult.fail(inv.getArgument(2), PerfPushErrorCode.OPTION_NOT_FOUND, null));

        PerfReceiveResult result = service.receive(command("b3", lines(2)));

        assertTrue(result.allFailed());
        assertEquals(0, result.getSuccess());
        assertEquals(2, result.getFail());
        assertEquals(PerfDataConstants.BATCH_LSTATE_PARTIAL, result.getLstate());
        assertEquals(PerfDataConstants.BATCH_LSTATE_PARTIAL, captureBatch().getLstate());
        verify(eventEmitter, never()).emitValueInject(any(), anyString());
    }

    /*--------------------------------- 幂等闸 ---------------------------------*/

    @Test
    void sameHash_replayReturnsFirstResultWithoutWriting() {
        when(lineProcessor.process(any(), any(), anyInt()))
                .thenAnswer(inv -> PerfLineResult.ok(inv.getArgument(2), "v" + inv.getArgument(2)));
        PerfPushCommand cmd = command("b4", lines(2));
        PerfDataRegister register = new PerfDataRegister();
        register.setRegname("CRM回款");
        when(locator.locateEnabled(anyString())).thenReturn(register);
        PerfDataBatch history = new PerfDataBatch();
        history.setBatchid("b4");
        PerfReceiveResult first = service.receive(cmd);
        history.setBodyhash(captureBatch().getBodyhash());
        history.setDetailjson(com.alibaba.fastjson2.JSON.toJSONString(first));
        //显式按参数路由覆盖 setUp 通用桩：二次调用同批次号返回历史台账，走重放分支
        when(batchDao.findByBatchId(anyString())).thenAnswer(inv ->
                "b4".equals(inv.getArgument(0)) ? history : null);

        PerfReceiveResult replayed = service.receive(cmd);

        assertTrue(replayed.isReplayed());
        assertEquals(first.getSuccess(), replayed.getSuccess());
        //重放不带来新增调用：process 仍是首次的 2 次、batch insert 仍是首次的 1 次
        verify(lineProcessor, org.mockito.Mockito.times(2)).process(any(), any(), anyInt());
        verify(batchDao, org.mockito.Mockito.times(1)).insert(any());
        //事件也只发首轮两条，重放零新增
        verify(eventEmitter, org.mockito.Mockito.times(2)).emitValueInject(any(), anyString());
    }

    @Test
    void differentHash_sameBatchId_conflicts() {
        PerfDataBatch history = new PerfDataBatch();
        history.setBatchid("b5");
        history.setBodyhash("a".repeat(64));
        when(batchDao.findByBatchId("b5")).thenReturn(history);

        PerfPushRequestException ex = assertThrows(PerfPushRequestException.class,
                () -> service.receive(command("b5", lines(1))));
        assertEquals(PerfPushErrorCode.BATCH_CONFLICT, ex.getErrorCode());
        verify(lineProcessor, never()).process(any(), any(), anyInt());
    }

    @Test
    void concurrentSameBatchId_insertConflict_translatesToRequestError() {
        when(lineProcessor.process(any(), any(), anyInt()))
                .thenAnswer(inv -> PerfLineResult.ok(inv.getArgument(2), "v"));
        org.mockito.Mockito.doThrow(new DuplicateKeyException("uk batch"))
                .when(batchDao).insert(any());

        PerfPushRequestException ex = assertThrows(PerfPushRequestException.class,
                () -> service.receive(command("b6", lines(1))));
        assertEquals(PerfPushErrorCode.BATCH_CONFLICT, ex.getErrorCode());
    }

    /*--------------------------------- 形状与行号 ---------------------------------*/

    @Test
    void overFiveHundredLines_throwsBatchLimit() {
        PerfPushCommand cmd = command("b7", lines(PerfDataConstants.PUSH_MAX_LINES + 1));
        PerfPushRequestException ex = assertThrows(PerfPushRequestException.class, () -> service.receive(cmd));
        assertEquals(PerfPushErrorCode.BATCH_LIMIT, ex.getErrorCode());
        verify(lineProcessor, never()).process(any(), any(), anyInt());
    }

    @Test
    void emptyLinesAndBlankBatchId_rejected() {
        PerfPushCommand empty = command("b8", List.of());
        assertThrows(IllegalArgumentException.class, () -> service.receive(empty));
        PerfPushCommand noId = command("  ", lines(1));
        assertThrows(IllegalArgumentException.class, () -> service.receive(noId));
    }

    @Test
    void overlengthBatchId_rejectedBeforeDbLookup() {
        String longId = "x".repeat(PerfDataConstants.BATCH_ID_MAX_LENGTH + 1);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.receive(command(longId, lines(1))));
        assertTrue(ex.getMessage().contains("批次号长度"));
        //入口形状闸拦截，不得走到批次查重/落库
        verify(batchDao, never()).findByBatchId(anyString());
    }

    @Test
    void omittedLineNo_defaultsToArrayOrdinal() {
        when(lineProcessor.process(any(), any(), anyInt()))
                .thenAnswer(inv -> PerfLineResult.ok(inv.getArgument(2), "v"));
        service.receive(command("b9", lines(3)));

        ArgumentCaptor<Integer> lineNos = ArgumentCaptor.forClass(Integer.class);
        verify(lineProcessor, org.mockito.Mockito.times(3)).process(any(), any(), lineNos.capture());
        assertEquals(List.of(1, 2, 3), lineNos.getAllValues());
    }

    @Test
    void duplicateExplicitLineNo_secondLineRecordedAsLineError() {
        when(lineProcessor.process(any(), any(), anyInt()))
                .thenAnswer(inv -> PerfLineResult.ok(inv.getArgument(2), "v"));
        List<PerfPushLine> lines = lines(2);
        lines.get(0).setLineNo(7);
        lines.get(1).setLineNo(7);

        PerfReceiveResult result = service.receive(command("b10", lines));

        //首次出现的行号 7 合法派发，第二个 7 判重复，不连坐首行
        assertEquals(1, result.getErrors().size());
        assertEquals(PerfPushErrorCode.DUPLICATE_LINE.name(), result.getErrors().get(0).getErrorCode());
        verify(lineProcessor, org.mockito.Mockito.times(1)).process(any(), any(), eq(7));
        assertEquals(2, result.getTotal());
        assertEquals(1, result.getSuccess());
    }

    /*--------------------------------- 指纹与回调 ---------------------------------*/

    @Test
    void bodyHash_ignoresMapKeyOrder() {
        Map<String, Object> bodyA = new LinkedHashMap<>();
        bodyA.put("batchId", "b11");
        bodyA.put("k", "v");
        Map<String, Object> bodyB = new LinkedHashMap<>();
        bodyB.put("k", "v");
        bodyB.put("batchId", "b11");
        when(lineProcessor.process(any(), any(), anyInt()))
                .thenAnswer(inv -> PerfLineResult.ok(inv.getArgument(2), "v"));
        PerfPushCommand a = command("b11", lines(1));
        a.setCanonicalBody(bodyA);
        PerfPushCommand b = command("b11", lines(1));
        b.setCanonicalBody(bodyB);

        service.receive(a);
        service.receive(b);
        ArgumentCaptor<PerfDataBatch> captor = ArgumentCaptor.forClass(PerfDataBatch.class);
        verify(batchDao, org.mockito.Mockito.times(2)).insert(captor.capture());
        assertEquals(captor.getAllValues().get(0).getBodyhash(),
                captor.getAllValues().get(1).getBodyhash());
    }

    @Test
    void callbackException_doesNotPolluteResult() {
        when(lineProcessor.process(any(), any(), anyInt()))
                .thenAnswer(inv -> PerfLineResult.ok(inv.getArgument(2), "v"));
        org.mockito.Mockito.doThrow(new RuntimeException("refresh down"))
                .when(injectCallback).afterValuesCommitted(any(), any());

        PerfReceiveResult result = service.receive(command("b12", lines(1)));

        assertTrue(result.allSuccess());
    }

    /*--------------------------------- 开放查询 ---------------------------------*/

    @Test
    void query_missingRegKey_rejected() {
        org.farm2.perf.dto.api.ApiPerfQueryDto dto = new org.farm2.perf.dto.api.ApiPerfQueryDto();
        //regKey 缺失
        assertThrows(IllegalArgumentException.class, () -> service.queryApiValues(dto, "api001"));
        verify(locator, never()).locateEnabled(anyString());
    }

    @Test
    void query_registerMissing_throws() {
        when(locator.locateEnabled("P-ik-vk")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.queryApiValues(queryDto(), "api001"));
        verify(valueDao, never()).queryData(any());
    }

    @Test
    void query_accountNotAllowed_throws() {
        org.farm2.perf.domain.PerfDataRegister reg = new org.farm2.perf.domain.PerfDataRegister();
        reg.setId("reg1");
        when(locator.locateEnabled("P-ik-vk")).thenReturn(reg);
        when(locator.isAccountAllowed(reg, "api001")).thenReturn(false);

        assertThrows(RuntimeException.class, () -> service.queryApiValues(queryDto(), "api001"));
        verify(valueDao, never()).queryData(any());
    }

    @Test
    void query_success_delegatesWithForcedActiveState() {
        org.farm2.perf.domain.PerfDataRegister reg = new org.farm2.perf.domain.PerfDataRegister();
        reg.setId("reg1");
        when(locator.locateEnabled("P-ik-vk")).thenReturn(reg);
        when(locator.isAccountAllowed(reg, "api001")).thenReturn(true);
        org.farm2.tools.db.DataResult expected = new org.farm2.tools.db.DataResult(List.of(), 0);
        when(valueDao.queryData(any())).thenReturn(expected);

        org.farm2.tools.db.DataResult actual = service.queryApiValues(queryDto(), "api001");
        assertEquals(expected, actual);
    }

    @Test
    void queryRegisters_paginatesAndAssemblesViewWithoutInternalFields() {
        PerfDataRegister optionReg = new PerfDataRegister();
        optionReg.setId("reg-internal-id");
        optionReg.setRegkey("P-crm-amount");
        optionReg.setRegname("CRM回款");
        optionReg.setState("1");
        optionReg.setSubjecttype("1");
        optionReg.setValuetype("11");
        optionReg.setIndkey("i_crm");
        optionReg.setValuekey("v_amount");
        optionReg.setScale(2);
        optionReg.setMinval(new java.math.BigDecimal("0"));
        optionReg.setMaxval(new java.math.BigDecimal("1000000"));
        optionReg.setPushwindowdays(7);
        optionReg.setOptionsjson("[{\"label\":\"优秀\",\"value\":\"opt_abcd1234\",\"score\":90}]");
        //以下内部字段即便有值也不得出现在开放响应里
        optionReg.setAllowedusers("[\"api001\"]");
        optionReg.setEventkey("USER.UPDATE");
        PerfDataRegister numberReg = new PerfDataRegister();
        numberReg.setRegkey("P-att-rate");
        numberReg.setRegname("出勤率");
        numberReg.setState("1");
        numberReg.setSubjecttype("1");
        numberReg.setValuetype("3");
        numberReg.setIndkey("i_att");
        numberReg.setValuekey("v_rate");
        numberReg.setOptionsjson(null);
        when(locator.listEnabledAllowed(eq("api001"), any(), any()))
                .thenReturn(List.of(optionReg, numberReg));

        org.farm2.perf.dto.api.ApiPerfRegisterQueryDto q =
                new org.farm2.perf.dto.api.ApiPerfRegisterQueryDto();
        q.setPage(1);
        q.setPageSize(1);
        org.farm2.tools.db.DataResult page1 = service.queryApiRegisters(q, "api001");

        //内存分页：总数 2、首页 1 条、总页数 2
        assertEquals(2, page1.getTotalSize());
        assertEquals(2, page1.getTotalPage());
        assertEquals(1, page1.getData().size());
        Map<String, Object> first = page1.getData().get(0);
        assertEquals("P-crm-amount", first.get("regKey"));
        assertEquals("CRM回款", first.get("regName"));
        assertEquals("11", first.get("valueType"));
        assertEquals(7, first.get("pushWindowDays"));
        //选项快照解析为结构化清单
        List<?> options = (List<?>) first.get("options");
        assertEquals(1, options.size());
        //库内 ID/账号白名单/事件绑定等内部治理字段一律不外露
        assertFalse(first.containsKey("id"));
        assertFalse(first.containsKey("allowedusers"));
        assertFalse(first.containsKey("eventkey"));
        assertFalse(first.containsKey("indid"));

        //数字型注册行选项宽容为空列表而非 null
        q.setPage(2);
        Map<String, Object> second = service.queryApiRegisters(q, "api001").getData().get(0);
        assertEquals("P-att-rate", second.get("regKey"));
        assertEquals(List.of(), second.get("options"));
    }

    @Test
    void queryRegisters_nullDtoAndNoVisibleRow_safeEmptyPage() {
        when(locator.listEnabledAllowed(any(), any(), any())).thenReturn(List.of());

        //null 请求体兜底为空条件，不抛异常；无可见行返回空页而非报错
        org.farm2.tools.db.DataResult result = service.queryApiRegisters(null, "api001");

        assertEquals(0, result.getTotalSize());
        assertTrue(result.getData().isEmpty());
        verify(locator).listEnabledAllowed(eq("api001"), isNull(), isNull());
    }

    @Test
    void queryRegisters_hugePage_integerOverflowReturnsEmptyPageInsteadOfThrowing() {
        when(locator.listEnabledAllowed(any(), any(), any()))
                .thenReturn(List.of(registerRow("P-a-v", "甲")));
        org.farm2.perf.dto.api.ApiPerfRegisterQueryDto q =
                new org.farm2.perf.dto.api.ApiPerfRegisterQueryDto();
        q.setPage(Integer.MAX_VALUE);
        q.setPageSize(500);

        //L1 回归：(page-1)*pageSize 的 int 溢出曾致 subList 负下标越界，long 运算后稳定收敛空页
        org.farm2.tools.db.DataResult result = service.queryApiRegisters(q, "api001");

        assertEquals(1, result.getTotalSize());
        assertTrue(result.getData().isEmpty());
    }

    @Test
    void queryRegisters_pageBelowOne_fallsBackToFirstPage() {
        when(locator.listEnabledAllowed(any(), any(), any()))
                .thenReturn(List.of(registerRow("P-a-v", "甲"), registerRow("P-b-v", "乙")));
        org.farm2.perf.dto.api.ApiPerfRegisterQueryDto q =
                new org.farm2.perf.dto.api.ApiPerfRegisterQueryDto();
        q.setPage(0);
        q.setPageSize(1);

        org.farm2.tools.db.DataResult result = service.queryApiRegisters(q, "api001");

        assertEquals(2, result.getTotalSize());
        assertEquals(1, result.getData().size());
        assertEquals("P-a-v", result.getData().get(0).get("regKey"));
    }

    @Test
    void queryRegisters_oversizedPageSize_cappedAt500() {
        when(locator.listEnabledAllowed(any(), any(), any())).thenReturn(List.of());
        org.farm2.perf.dto.api.ApiPerfRegisterQueryDto q =
                new org.farm2.perf.dto.api.ApiPerfRegisterQueryDto();
        q.setPageSize(99999);

        assertEquals(500, service.queryApiRegisters(q, "api001").getPageSize());
    }

    private PerfDataRegister registerRow(String regKey, String regName) {
        PerfDataRegister reg = new PerfDataRegister();
        reg.setRegkey(regKey);
        reg.setRegname(regName);
        reg.setState("1");
        return reg;
    }

    private org.farm2.perf.dto.api.ApiPerfQueryDto queryDto() {
        org.farm2.perf.dto.api.ApiPerfQueryDto dto = new org.farm2.perf.dto.api.ApiPerfQueryDto();
        dto.setRegKey("P-ik-vk");
        dto.setSubjectKey("zhangsan");
        dto.setBeginDate("20261101");
        dto.setEndDate("20261130");
        return dto;
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfPushCommand command(String batchId, List<PerfPushLine> lines) {
        PerfPushCommand cmd = new PerfPushCommand();
        cmd.setSource(PerfDataSourceEnum.HTTP.getCode());
        cmd.setBatchId(batchId);
        cmd.setApiUser("api001");
        cmd.setLines(lines);
        return cmd;
    }

    private List<PerfPushLine> lines(int n) {
        List<PerfPushLine> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            PerfPushLine line = new PerfPushLine();
            line.setRegKey("P-ik-vk");
            line.setSubjectKey("u" + i);
            line.setOccurDate("20261116");
            line.setValue("10");
            list.add(line);
        }
        return list;
    }

    private PerfDataBatch captureBatch() {
        ArgumentCaptor<PerfDataBatch> captor = ArgumentCaptor.forClass(PerfDataBatch.class);
        verify(batchDao).insert(captor.capture());
        return captor.getValue();
    }
}
