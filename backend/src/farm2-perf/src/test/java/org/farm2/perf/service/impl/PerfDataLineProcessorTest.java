package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfDataSourceEnum;
import org.farm2.perf.constant.PerfPushErrorCode;
import org.farm2.perf.dao.PerfDataValueDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfDataValue;
import org.farm2.perf.dto.data.PerfLineResult;
import org.farm2.perf.dto.data.PerfPushCommand;
import org.farm2.perf.dto.data.PerfPushLine;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F6-2 逐行处理器单测：regKey 定位、行级错误码逐径、快照校验、uk 兜底与装配口径。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfDataLineProcessorTest {

    private static final String REG_KEY = "P-crm_amount-amount";
    private static final String API_USER = "api001";

    @Mock
    private PerfRegisterLocator locator;
    @Mock
    private PerfDataValueDao valueDao;

    private PerfDataLineProcessor processor;

    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);

    @BeforeEach
    void setUp() {
        processor = new PerfDataLineProcessor(locator, valueDao);
        FarmCaches.getInstance().removeBySubKey("PDR", FarmCacheKeys.PERF_DATA_REGISTER);
        //默认白名单放行（注册行 ALLOWEDUSERS 为空的真实语义）；拒绝用例显式 stub false 覆盖
        when(locator.isAccountAllowed(any(), anyString())).thenReturn(true);
    }

    /*--------------------------------- 成功路径 ---------------------------------*/

    @Test
    void numberLine_success_scalesAndAssemblesFromRegister() {
        when(locator.locateEnabled(REG_KEY)).thenReturn(numberRegister());
        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, "zhangsan", today(), "12.3"), 1);

        assertTrue(result.isSuccess());
        assertNotNull(result.getValueId());
        ArgumentCaptor<PerfDataValue> captor = ArgumentCaptor.forClass(PerfDataValue.class);
        verify(valueDao).insert(captor.capture());
        PerfDataValue saved = captor.getValue();
        assertEquals(0, new BigDecimal("12.30").compareTo(saved.getNumval()));
        assertNull(saved.getOptval());
        assertEquals(REG_ID, saved.getRegisterid());
        assertEquals("1", saved.getSubjecttype());
        assertEquals("zhangsan", saved.getSubjectkey());
        assertEquals("crm_amount", saved.getIndkey());
        assertEquals("amount", saved.getValuekey());
        assertEquals(PerfDataSourceEnum.HTTP.getCode(), saved.getSource());
        assertEquals("b1", saved.getBatchid());
        assertEquals(1, saved.getLineno());
        assertEquals(PerfDataConstants.POOL_STATE_ACTIVE, saved.getState());
        assertEquals(API_USER, saved.getCuserkey());
    }

    @Test
    void optionLine_success_persistsOptval() {
        PerfDataRegister reg = numberRegister();
        reg.setValuetype(PerfDataConstants.VALUE_TYPE_OPTION);
        reg.setOptionsjson("[{\"label\":\"是\",\"value\":\"opt_aaaaaaaa\"},{\"label\":\"否\",\"value\":\"opt_bbbbbbbb\"}]");
        when(locator.locateEnabled(REG_KEY)).thenReturn(reg);

        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, "zhangsan", today(), "opt_bbbbbbbb"), 1);

        assertTrue(result.isSuccess());
        ArgumentCaptor<PerfDataValue> captor = ArgumentCaptor.forClass(PerfDataValue.class);
        verify(valueDao).insert(captor.capture());
        assertEquals("opt_bbbbbbbb", captor.getValue().getOptval());
        assertNull(captor.getValue().getNumval());
    }

    @Test
    void companySubjectKey_blankInputBecomesNone() {
        PerfDataRegister reg = numberRegister();
        reg.setSubjecttype("3");
        when(locator.locateEnabled(REG_KEY)).thenReturn(reg);

        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, null, today(), "1"), 1);

        assertTrue(result.isSuccess());
        ArgumentCaptor<PerfDataValue> captor = ArgumentCaptor.forClass(PerfDataValue.class);
        verify(valueDao).insert(captor.capture());
        assertEquals(PerfDataConstants.COMPANY_SUBJECTKEY, captor.getValue().getSubjectkey());
    }

    /*--------------------------------- 注册行闸 ---------------------------------*/

    @Test
    void blankRegKey_returnsNotFound() {
        PerfLineResult result = processor.process(httpCommand(), line(null, "u1", today(), "1"), 1);
        assertEquals(PerfPushErrorCode.REGISTER_NOT_FOUND.name(), result.getErrorCode());
        verify(locator, never()).locateEnabled(anyString());
    }

    @Test
    void registerMissing_returnsNotFound() {
        when(locator.locateEnabled(anyString())).thenReturn(null);
        when(locator.locateActive(anyString())).thenReturn(null);

        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, "u1", today(), "1"), 1);

        assertFalse(result.isSuccess());
        assertEquals(PerfPushErrorCode.REGISTER_NOT_FOUND.name(), result.getErrorCode());
        verify(valueDao, never()).insert(any());
    }

    @Test
    void registerDisabled_returnsDisabled() {
        when(locator.locateEnabled(anyString())).thenReturn(null);
        PerfDataRegister disabled = numberRegister();
        disabled.setState(PerfDataConstants.REG_STATE_DISABLED);
        when(locator.locateActive(anyString())).thenReturn(disabled);

        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, "u1", today(), "1"), 1);

        assertEquals(PerfPushErrorCode.REGISTER_DISABLED.name(), result.getErrorCode());
    }

    @Test
    void personSubjectBlankKey_returnsNotFound() {
        when(locator.locateEnabled(REG_KEY)).thenReturn(numberRegister());
        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, null, today(), "1"), 1);
        assertEquals(PerfPushErrorCode.REGISTER_NOT_FOUND.name(), result.getErrorCode());
        assertTrue(result.getErrorMessage().contains("主体键"));
    }

    /*--------------------------------- 账号闸（仅 HTTP） ---------------------------------*/

    @Test
    void httpUserNotInWhitelist_rejected() {
        PerfDataRegister reg = numberRegister();
        reg.setAllowedusers("[\"other\",\"someone\"]");
        when(locator.locateEnabled(REG_KEY)).thenReturn(reg);
        when(locator.isAccountAllowed(reg, API_USER)).thenReturn(false);

        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, "u1", today(), "1"), 1);

        assertEquals(PerfPushErrorCode.ACCOUNT_NOT_ALLOWED.name(), result.getErrorCode());
    }

    @Test
    void httpUserInWhitelist_passes() {
        PerfDataRegister reg = numberRegister();
        reg.setAllowedusers("[\"" + API_USER + "\"]");
        when(locator.locateEnabled(REG_KEY)).thenReturn(reg);
        when(locator.isAccountAllowed(reg, API_USER)).thenReturn(true);

        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, "u1", today(), "1"), 1);

        assertTrue(result.isSuccess());
    }

    @Test
    void excelSource_skipsWhitelist() {
        PerfDataRegister reg = numberRegister();
        reg.setAllowedusers("[\"other\"]");
        when(locator.locateEnabled(REG_KEY)).thenReturn(reg);
        when(locator.isAccountAllowed(reg, "admin01")).thenReturn(true);
        PerfPushCommand cmd = httpCommand();
        cmd.setSource(PerfDataSourceEnum.EXCEL.getCode());
        cmd.setApiUser("admin01");

        PerfLineResult result = processor.process(cmd, line(REG_KEY, "u1", today(), "1"), 1);

        assertTrue(result.isSuccess());
    }

    /*--------------------------------- 日期与窗口 ---------------------------------*/

    @Test
    void fakeDate_rejectedAsWindowError() {
        when(locator.locateEnabled(REG_KEY)).thenReturn(numberRegister());
        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, "u1", "20260230", "1"), 1);
        assertEquals(PerfPushErrorCode.OCCURDATE_OUT_OF_WINDOW.name(), result.getErrorCode());
    }

    @Test
    void outOfWindow_rejected() {
        PerfDataRegister reg = numberRegister();
        reg.setPushwindowdays(1);
        when(locator.locateEnabled(REG_KEY)).thenReturn(reg);
        String old = LocalDate.now().minusDays(3).format(FMT);

        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, "u1", old, "1"), 1);

        assertEquals(PerfPushErrorCode.OCCURDATE_OUT_OF_WINDOW.name(), result.getErrorCode());
    }

    @Test
    void windowBoundary_passes() {
        PerfDataRegister reg = numberRegister();
        reg.setPushwindowdays(1);
        when(locator.locateEnabled(REG_KEY)).thenReturn(reg);
        String boundary = LocalDate.now().plusDays(1).format(FMT);

        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, "u1", boundary, "1"), 1);

        assertTrue(result.isSuccess());
    }

    /*--------------------------------- 值校验 ---------------------------------*/

    @Test
    void nonNumeric_returnsTypeUnsupported() {
        when(locator.locateEnabled(REG_KEY)).thenReturn(numberRegister());
        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, "u1", today(), "abc"), 1);
        assertEquals(PerfPushErrorCode.VALUE_TYPE_UNSUPPORTED.name(), result.getErrorCode());
    }

    @Test
    void scaleExceeded_returnsScaleError() {
        PerfDataRegister reg = numberRegister();
        reg.setScale(2);
        when(locator.locateEnabled(REG_KEY)).thenReturn(reg);
        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, "u1", today(), "1.234"), 1);
        assertEquals(PerfPushErrorCode.VALUE_SCALE.name(), result.getErrorCode());
    }

    @Test
    void outOfRange_returnsRangeError() {
        when(locator.locateEnabled(REG_KEY)).thenReturn(numberRegister());
        PerfLineResult high = processor.process(httpCommand(), line(REG_KEY, "u1", today(), "999"), 1);
        PerfLineResult low = processor.process(httpCommand(), line(REG_KEY, "u1", today(), "0.5"), 2);
        assertEquals(PerfPushErrorCode.VALUE_OUT_OF_RANGE.name(), high.getErrorCode());
        assertEquals(PerfPushErrorCode.VALUE_OUT_OF_RANGE.name(), low.getErrorCode());
    }

    @Test
    void optionMissing_returnsOptionNotFound() {
        PerfDataRegister reg = numberRegister();
        reg.setValuetype(PerfDataConstants.VALUE_TYPE_OPTION);
        reg.setOptionsjson("[{\"label\":\"是\",\"value\":\"opt_aaaaaaaa\"}]");
        when(locator.locateEnabled(REG_KEY)).thenReturn(reg);

        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, "u1", today(), "opt_zzzzzzzz"), 1);

        assertEquals(PerfPushErrorCode.OPTION_NOT_FOUND.name(), result.getErrorCode());
    }

    /*--------------------------------- uk 兜底 ---------------------------------*/

    @Test
    void duplicateKeyException_translatesToDuplicateLine() {
        when(locator.locateEnabled(REG_KEY)).thenReturn(numberRegister());
        org.mockito.Mockito.doThrow(new DuplicateKeyException("uk")).when(valueDao).insert(any());

        PerfLineResult result = processor.process(httpCommand(), line(REG_KEY, "u1", today(), "10"), 1);

        assertEquals(PerfPushErrorCode.DUPLICATE_LINE.name(), result.getErrorCode());
        assertFalse(result.isSuccess());
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private static final String REG_ID = "reg1";

    private PerfDataRegister numberRegister() {
        PerfDataRegister reg = new PerfDataRegister();
        reg.setId(REG_ID);
        reg.setRegkey(REG_KEY);
        reg.setIndkey("crm_amount");
        reg.setValuekey("amount");
        reg.setValuetype(PerfDataConstants.VALUE_TYPE_NUMBER);
        reg.setSubjecttype("1");
        reg.setState(PerfDataConstants.REG_STATE_ACTIVE);
        reg.setScale(2);
        reg.setMinval(new BigDecimal("1"));
        reg.setMaxval(new BigDecimal("100"));
        reg.setPushwindowdays(null);
        return reg;
    }

    private PerfPushCommand httpCommand() {
        PerfPushCommand cmd = new PerfPushCommand();
        cmd.setSource(PerfDataSourceEnum.HTTP.getCode());
        cmd.setBatchId("b1");
        cmd.setApiUser(API_USER);
        return cmd;
    }

    private PerfPushLine line(String regKey, String subjectKey, String occurDate, String value) {
        PerfPushLine line = new PerfPushLine();
        line.setRegKey(regKey);
        line.setSubjectKey(subjectKey);
        line.setOccurDate(occurDate);
        line.setValue(value);
        return line;
    }

    private String today() {
        return LocalDate.now().format(FMT);
    }
}
