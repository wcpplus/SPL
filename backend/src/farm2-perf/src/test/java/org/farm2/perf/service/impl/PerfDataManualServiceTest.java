package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfPushErrorCode;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.dto.data.PerfLineResult;
import org.farm2.perf.dto.data.PerfManualValueDto;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.perf.service.PerfDataReceiveServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 手工录入服务单测：注册行 ID 定位、公司 NONE 补全、MANUAL 来源与批次前缀、
 * 停用/缺失拦截、接收中枢行级错误中文透传。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfDataManualServiceTest {

    @Mock
    private PerfDataRegisterDao registerDao;
    @Mock
    private PerfDataReceiveServiceInter receiveService;

    private PerfDataManualService service;

    @BeforeEach
    void setUp() {
        service = new PerfDataManualService(registerDao, receiveService);
    }

    private PerfDataRegister personNumberRegister() {
        PerfDataRegister r = new PerfDataRegister();
        r.setId("reg1");
        r.setRegname("CRM回款金额（人）");
        r.setRegkey("P-crm_amount-amount");
        r.setSubjecttype("1");
        r.setValuetype(PerfDataConstants.VALUE_TYPE_NUMBER);
        r.setState(PerfDataConstants.REG_STATE_ACTIVE);
        return r;
    }

    private PerfDataRegister companyOptionRegister() {
        PerfDataRegister r = new PerfDataRegister();
        r.setId("reg2");
        r.setRegname("合规达标（公司）");
        r.setRegkey("C-compliance-ok");
        r.setSubjecttype("3");
        r.setValuetype(PerfDataConstants.VALUE_TYPE_OPTION);
        r.setState(PerfDataConstants.REG_STATE_ACTIVE);
        return r;
    }

    private PerfManualValueDto dto(String registerId, String subjectKey, String occurDate, String value) {
        PerfManualValueDto dto = new PerfManualValueDto();
        dto.setRegisterId(registerId);
        dto.setSubjectKey(subjectKey);
        dto.setOccurDate(occurDate);
        dto.setValue(value);
        return dto;
    }

    private PerfReceiveResult okResult() {
        PerfReceiveResult r = new PerfReceiveResult();
        r.setTotal(1);
        r.setSuccess(1);
        r.setFail(0);
        r.setLstate(PerfDataConstants.BATCH_LSTATE_ALL_SUCCESS);
        return r;
    }

    @Test
    void insert_personNumber_dispatchesManualCommand() {
        PerfDataRegister reg = personNumberRegister();
        when(registerDao.findById("reg1")).thenReturn(reg);
        when(receiveService.receive(any())).thenReturn(okResult());

        service.insert(dto("reg1", "zhangsan", "20261205", "12.5"), "admin01");

        ArgumentCaptor<PerfPushCommand> captor = ArgumentCaptor.forClass(PerfPushCommand.class);
        verify(receiveService).receive(captor.capture());
        PerfPushCommand cmd = captor.getValue();
        assertEquals("4", cmd.getSource());
        assertTrue(cmd.getBatchId().startsWith(PerfDataConstants.BATCH_PREFIX_MANUAL));
        assertEquals("admin01", cmd.getApiUser());
        assertEquals(1, cmd.getLines().size());
        assertEquals("P-crm_amount-amount", cmd.getLines().get(0).getRegKey());
        assertEquals("zhangsan", cmd.getLines().get(0).getSubjectKey());
        assertEquals("20261205", cmd.getLines().get(0).getOccurDate());
        assertEquals("12.5", cmd.getLines().get(0).getValue());
    }

    @Test
    void insert_companyBlankSubject_becomesNone() {
        when(registerDao.findById("reg2")).thenReturn(companyOptionRegister());
        when(receiveService.receive(any())).thenReturn(okResult());

        service.insert(dto("reg2", "  ", "20261205", "opt_aaaaaaaa"), "admin01");

        ArgumentCaptor<PerfPushCommand> captor = ArgumentCaptor.forClass(PerfPushCommand.class);
        verify(receiveService).receive(captor.capture());
        assertEquals(PerfDataConstants.COMPANY_SUBJECTKEY,
                captor.getValue().getLines().get(0).getSubjectKey());
    }

    @Test
    void insert_registerMissing_throwsWithoutReceive() {
        when(registerDao.findById("x")).thenReturn(null);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.insert(dto("x", "u1", "20261205", "1"), "admin01"));
        assertTrue(ex.getMessage().contains("未找到匹配的数据注册行"));
        verify(receiveService, never()).receive(any());
    }

    @Test
    void insert_disabledRegister_throwsWithoutReceive() {
        PerfDataRegister disabled = personNumberRegister();
        disabled.setState(PerfDataConstants.REG_STATE_DISABLED);
        when(registerDao.findById("reg1")).thenReturn(disabled);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.insert(dto("reg1", "u1", "20261205", "1"), "admin01"));
        assertTrue(ex.getMessage().contains("已停用"));
        verify(receiveService, never()).receive(any());
    }

    @Test
    void insert_personBlankSubject_throwsWithoutReceive() {
        when(registerDao.findById("reg1")).thenReturn(personNumberRegister());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.insert(dto("reg1", "", "20261205", "1"), "admin01"));
        assertTrue(ex.getMessage().contains("主体不能为空"));
        verify(receiveService, never()).receive(any());
    }

    @Test
    void insert_blankRequiredFields_throwsWithoutReceive() {
        assertThrows(IllegalArgumentException.class,
                () -> service.insert(dto("reg1", "u1", "", "1"), "admin01"));
        assertThrows(IllegalArgumentException.class,
                () -> service.insert(dto("reg1", "u1", "20261205", " "), "admin01"));
        verify(receiveService, never()).receive(any());
    }

    @Test
    void insert_lineValidationFailed_passesChineseMessageThrough() {
        when(registerDao.findById("reg1")).thenReturn(personNumberRegister());
        PerfReceiveResult failed = new PerfReceiveResult();
        failed.setTotal(1);
        failed.setSuccess(0);
        failed.setFail(1);
        failed.setErrors(List.of(PerfLineResult.fail(1,
                PerfPushErrorCode.OCCURDATE_OUT_OF_WINDOW, "超出允许窗口 7 天")));
        when(receiveService.receive(any())).thenReturn(failed);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.insert(dto("reg1", "u1", "20200101", "1"), "admin01"));
        assertTrue(ex.getMessage().contains("超出允许窗口 7 天"));
    }
}
