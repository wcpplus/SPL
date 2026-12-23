package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfPushErrorCode;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.perf.service.PerfDataReceiveServiceInter;
import org.farm2.report.excel.ExcelColumn;
import org.farm2.report.excel.FarmExcel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F6-2 Excel 服务单测：regKey 定位（四列模板）、范围闭包、物理行号、公司 NONE、错误回执。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfDataExcelServiceTest {

    private static final String PERSON_KEY = "P-crm_amount-amount";
    private static final String COMPANY_KEY = "C-compliance-ok";

    @Mock
    private PerfDataRegisterDao registerDao;
    @Mock
    private PerfRegisterLocator locator;
    @Mock
    private PerfDataReceiveServiceInter receiveService;

    private PerfDataExcelService service;

    @BeforeEach
    void setUp() {
        service = new PerfDataExcelService(registerDao, locator, receiveService);
    }

    private PerfDataRegister personRegister() {
        PerfDataRegister r = new PerfDataRegister();
        r.setId("reg1");
        r.setRegname("CRM回款金额（人）");
        r.setRegkey(PERSON_KEY);
        r.setSubjecttype("1");
        r.setIndkey("crm_amount");
        r.setValuekey("amount");
        r.setValuetype(PerfDataConstants.VALUE_TYPE_NUMBER);
        r.setState("1");
        return r;
    }

    private PerfDataRegister companyOptionRegister() {
        PerfDataRegister r = new PerfDataRegister();
        r.setId("reg2");
        r.setRegname("合规达标（公司）");
        r.setRegkey(COMPANY_KEY);
        r.setSubjecttype("3");
        r.setIndkey("compliance");
        r.setValuekey("ok");
        r.setValuetype(PerfDataConstants.VALUE_TYPE_OPTION);
        r.setOptionsjson("[{\"label\":\"是\",\"value\":\"opt_aaaaaaaa\"},{\"label\":\"否\",\"value\":\"opt_bbbbbbbb\"}]");
        r.setState("1");
        return r;
    }

    @Test
    void templateColumns_fiveColumnsWithRegKeyDropdownAndLegend() {
        when(registerDao.findEnabledByIds(List.of("reg1", "reg2")))
                .thenReturn(List.of(personRegister(), companyOptionRegister()));

        List<ExcelColumn> columns = service.templateColumns(List.of("reg1", "reg2"));

        assertEquals(5, columns.size());
        assertEquals("注册Key", columns.get(0).getTitle());
        assertTrue(columns.get(0).isRequired());
        //注册 key 下拉与 key→名称批注对照
        assertEquals(List.of(PERSON_KEY, COMPANY_KEY), columns.get(0).getOptions());
        assertTrue(columns.get(0).getComment().contains(PERSON_KEY + "=CRM回款金额（人）"));
        //选项型注册行的值下拉合并去重
        assertEquals(List.of("opt_aaaaaaaa", "opt_bbbbbbbb"), columns.get(3).getOptions());
        assertTrue(columns.get(3).isRequired());
        //第五列备注选填
        assertEquals("备注", columns.get(4).getTitle());
        assertFalse(columns.get(4).isRequired());
        assertEquals(5, service.dataTitles().size());
    }

    @Test
    void templateColumns_emptyScope_throws() {
        when(registerDao.findEnabledByIds(any())).thenReturn(List.of());
        assertThrows(IllegalArgumentException.class,
                () -> service.templateColumns(List.of("x")));
    }

    @Test
    void importData_validRegKey_dispatchedWithPhysicalRowNo() {
        PerfDataRegister reg = personRegister();
        when(registerDao.findEnabledByIds(List.of("reg1"))).thenReturn(List.of(reg));
        when(locator.locateEnabled(PERSON_KEY)).thenReturn(reg);
        when(receiveService.receive(any())).thenAnswer(inv -> {
            PerfReceiveResult r = new PerfReceiveResult();
            PerfPushCommand cmd = inv.getArgument(0);
            r.setBatchId(cmd.getBatchId());
            r.setTotal(cmd.getLines().size());
            r.setSuccess(cmd.getLines().size());
            r.setFail(0);
            r.setLstate(PerfDataConstants.BATCH_LSTATE_ALL_SUCCESS);
            return r;
        });
        //四列：注册Key/主体/业务日期/值
        byte[] file = excel(row(PERSON_KEY, "zhangsan", "20261116", "12.5"));

        PerfDataExcelService.ExcelImportOutcome outcome =
                service.importData(new ByteArrayInputStream(file), List.of("reg1"), "admin01");

        ArgumentCaptor<PerfPushCommand> captor = ArgumentCaptor.forClass(PerfPushCommand.class);
        verify(receiveService).receive(captor.capture());
        PerfPushCommand cmd = captor.getValue();
        assertTrue(cmd.getBatchId().startsWith(PerfDataConstants.BATCH_PREFIX_EXCEL));
        assertEquals("2", cmd.getSource());
        assertEquals("admin01", cmd.getApiUser());
        assertEquals(1, cmd.getLines().size());
        //物理行号 2（表头占第 1 行），定位用 regKey
        assertEquals(2, cmd.getLines().get(0).getLineNo());
        assertEquals(PERSON_KEY, cmd.getLines().get(0).getRegKey());
        assertEquals("zhangsan", cmd.getLines().get(0).getSubjectKey());
        assertTrue(outcome.result().allSuccess());
        assertTrue(outcome.errorRows().isEmpty());
    }

    @Test
    void importData_companyRow_subjectKeyBecomesNone() {
        PerfDataRegister reg = companyOptionRegister();
        when(registerDao.findEnabledByIds(List.of("reg2"))).thenReturn(List.of(reg));
        when(locator.locateEnabled(COMPANY_KEY)).thenReturn(reg);
        when(receiveService.receive(any())).thenAnswer(inv -> {
            PerfReceiveResult r = new PerfReceiveResult();
            r.setSuccess(1);
            r.setLstate(PerfDataConstants.BATCH_LSTATE_ALL_SUCCESS);
            return r;
        });
        //公司行主体列留空
        byte[] file = excel(row(COMPANY_KEY, "", "20261116", "opt_aaaaaaaa"));

        service.importData(new ByteArrayInputStream(file), List.of("reg2"), "admin01");

        ArgumentCaptor<PerfPushCommand> captor = ArgumentCaptor.forClass(PerfPushCommand.class);
        verify(receiveService).receive(captor.capture());
        assertEquals(PerfDataConstants.COMPANY_SUBJECTKEY, captor.getValue().getLines().get(0).getSubjectKey());
    }

    @Test
    void importData_regKeyNotRegistered_lineErrorWithoutReceive() {
        when(registerDao.findEnabledByIds(List.of("reg1"))).thenReturn(List.of(personRegister()));
        when(locator.locateEnabled(anyString())).thenReturn(null);
        when(locator.locateActive(anyString())).thenReturn(null);
        byte[] bad = excel(row("P-no-such-v", "u1", "20261116", "1"));

        PerfDataExcelService.ExcelImportOutcome outcome =
                service.importData(new ByteArrayInputStream(bad), List.of("reg1"), "admin01");

        verify(receiveService, never()).receive(any());
        assertEquals(1, outcome.result().getFail());
        assertEquals(PerfPushErrorCode.REGISTER_NOT_FOUND.name(),
                outcome.result().getErrors().get(0).getErrorCode());
        //错误回执含物理行号与原始五列
        assertEquals(2, outcome.errorRows().get(0).getRowNo());
        assertEquals(5, outcome.errorRows().get(0).getValues().size());
        assertEquals(5, outcome.dataTitles().size());
    }

    @Test
    void importData_noteColumn_echoedInErrorReceiptButNotDispatched() {
        when(registerDao.findEnabledByIds(List.of("reg1"))).thenReturn(List.of(personRegister()));
        when(locator.locateEnabled(anyString())).thenReturn(null);
        when(locator.locateActive(anyString())).thenReturn(null);
        //带业务备注的错行
        byte[] bad = excel(rowWithNote(PERSON_KEY, "u1", "20261116", "1", "11月CRM回款-张三"));

        PerfDataExcelService.ExcelImportOutcome outcome =
                service.importData(new ByteArrayInputStream(bad), List.of("reg1"), "admin01");

        //备注不参与定位（仍按 regKey 未注册判错），但错误回执第 5 列原样带回
        verify(receiveService, never()).receive(any());
        assertEquals(PerfPushErrorCode.REGISTER_NOT_FOUND.name(),
                outcome.result().getErrors().get(0).getErrorCode());
        List<String> raw = outcome.errorRows().get(0).getValues();
        assertEquals("11月CRM回款-张三", raw.get(4));
    }

    @Test
    void importData_disabledRegister_mapsDisabledCode() {
        PerfDataRegister disabled = personRegister();
        disabled.setState(PerfDataConstants.REG_STATE_DISABLED);
        when(registerDao.findEnabledByIds(List.of("reg1"))).thenReturn(List.of(personRegister()));
        when(locator.locateEnabled(anyString())).thenReturn(null);
        when(locator.locateActive(anyString())).thenReturn(disabled);
        byte[] file = excel(row(PERSON_KEY, "u1", "20261116", "1"));

        PerfDataExcelService.ExcelImportOutcome outcome =
                service.importData(new ByteArrayInputStream(file), List.of("reg1"), "admin01");

        verify(receiveService, never()).receive(any());
        assertEquals(PerfPushErrorCode.REGISTER_DISABLED.name(),
                outcome.result().getErrors().get(0).getErrorCode());
    }

    @Test
    void importData_regKeyOutsideTemplateScope_rejected() {
        PerfDataRegister inScope = personRegister();
        PerfDataRegister outside = companyOptionRegister();
        when(registerDao.findEnabledByIds(List.of("reg1"))).thenReturn(List.of(inScope));
        //regKey 能定位到注册行，但不在本次模板范围 reg1 内
        when(locator.locateEnabled(COMPANY_KEY)).thenReturn(outside);
        byte[] file = excel(row(COMPANY_KEY, "", "20261116", "opt_aaaaaaaa"));

        PerfDataExcelService.ExcelImportOutcome outcome =
                service.importData(new ByteArrayInputStream(file), List.of("reg1"), "admin01");

        verify(receiveService, never()).receive(any());
        assertEquals(PerfPushErrorCode.REGISTER_NOT_FOUND.name(),
                outcome.result().getErrors().get(0).getErrorCode());
        assertTrue(outcome.result().getErrors().get(0).getErrorMessage().contains("模板勾选范围"));
    }

    @Test
    void importData_blankRegKey_lineError() {
        when(registerDao.findEnabledByIds(List.of("reg1"))).thenReturn(List.of(personRegister()));
        byte[] file = excel(row("", "u1", "20261116", "1"));

        PerfDataExcelService.ExcelImportOutcome outcome =
                service.importData(new ByteArrayInputStream(file), List.of("reg1"), "admin01");

        verify(receiveService, never()).receive(any());
        assertFalse(outcome.result().allSuccess());
        assertEquals(PerfPushErrorCode.REGISTER_NOT_FOUND.name(),
                outcome.result().getErrors().get(0).getErrorCode());
    }

    @Test
    void importData_emptyScope_throws() {
        when(registerDao.findEnabledByIds(any())).thenReturn(List.of());
        assertThrows(IllegalArgumentException.class,
                () -> service.importData(new ByteArrayInputStream(new byte[0]), List.of("x"), "a"));
    }

    /*--------------------------------- 夹具：真实 xlsx 字节（五列，备注选填） ---------------------------------*/

    /** 一行四值（无备注），按 regKey/subjectKey/occurDate/value 顺序，备注列留空 */
    private String[] row(String regKey, String subjectKey, String occurDate, String value) {
        return new String[]{regKey, subjectKey, occurDate, value, ""};
    }

    /** 一行五值（带备注） */
    private String[] rowWithNote(String regKey, String subjectKey, String occurDate, String value, String note) {
        return new String[]{regKey, subjectKey, occurDate, value, note};
    }

    private byte[] excel(String[]... rows) {
        List<ExcelColumn> columns = service.templateColumnsLight();
        List<java.util.Map<String, Object>> data = new java.util.ArrayList<>();
        for (String[] tuple : rows) {
            java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put(PerfDataExcelService.COL_REGKEY, tuple[0]);
            row.put(PerfDataExcelService.COL_SUBJECTKEY, tuple[1]);
            row.put(PerfDataExcelService.COL_OCCURDATE, tuple[2]);
            row.put(PerfDataExcelService.COL_VALUE, tuple[3]);
            row.put(PerfDataExcelService.COL_NOTE, tuple[4]);
            data.add(row);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        FarmExcel.write(out, service.sheetName(), columns, data);
        return out.toByteArray();
    }
}
