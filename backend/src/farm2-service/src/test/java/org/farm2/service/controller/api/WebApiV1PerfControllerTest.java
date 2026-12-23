package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import org.farm2.base.exception.FarmAccessLimitException;
import org.farm2.base.utils.FarmAccessLimitUtils;
import org.farm2.luser.domain.LocalUser;
import org.farm2.perf.constant.PerfPushErrorCode;
import org.farm2.perf.dto.api.ApiPerfPushDto;
import org.farm2.perf.dto.api.ApiPerfPushItem;
import org.farm2.perf.dto.api.ApiPerfPushResponse;
import org.farm2.perf.dto.api.ApiPerfQueryDto;
import org.farm2.perf.dto.api.ApiPerfRegisterQueryDto;
import org.farm2.perf.dto.data.PerfLineResult;
import org.farm2.perf.dto.data.PerfReceiveResult;
import org.farm2.perf.exception.PerfPushRequestException;
import org.farm2.perf.service.PerfDataReceiveServiceInter;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.tools.web.FarmResponseResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * F6-2 开放接口控制器单测：三态响应映射、请求级错误收口、鉴权/频控异常分类，
 * 以及错误响应不泄露 token/IP/异常原文的安全断言。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WebApiV1PerfControllerTest {

    @Mock
    private PerfDataReceiveServiceInter receiveService;
    @Mock
    private HttpServletRequest request;

    private WebApiV1PerfController controller;

    @BeforeEach
    void setUp() {
        controller = new WebApiV1PerfController(receiveService);
    }

    private ApiPerfPushDto pushDto() {
        ApiPerfPushItem item = new ApiPerfPushItem();
        item.setRegKey("P-ik-vk");
        item.setSubjectKey("zhangsan");
        item.setOccurDate("20261116");
        item.setValue("10");
        ApiPerfPushDto dto = new ApiPerfPushDto();
        dto.setBatchId("b1");
        dto.setItems(List.of(item));
        return dto;
    }

    private LocalUser apiUser() {
        LocalUser user = new LocalUser();
        user.setLoginname("api001");
        return user;
    }

    private PerfReceiveResult serviceResult(int total, int success, int fail, boolean replayed) {
        PerfReceiveResult r = new PerfReceiveResult();
        r.setBatchId("b1");
        r.setTotal(total);
        r.setSuccess(success);
        r.setFail(fail);
        r.setReplayed(replayed);
        if (fail > 0) {
            r.setErrors(List.of(PerfLineResult.fail(1, PerfPushErrorCode.VALUE_OUT_OF_RANGE, null)));
        }
        r.setLstate(fail == 0 ? "1" : "2");
        return r;
    }

    @Test
    void push_allSuccess_returnsCodeOne() {
        when(receiveService.receive(any())).thenReturn(serviceResult(1, 1, 0, false));
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class);
             MockedStatic<FarmAccessLimitUtils> limit = mockStatic(FarmAccessLimitUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.push(pushDto(), request);

            assertEquals(1, resp.getCode());
            ApiPerfPushResponse data = (ApiPerfPushResponse) resp.getData();
            assertEquals("b1", data.getBatchId());
            assertEquals(1, data.getTotal());
            assertFalse(data.isReplayed());
            assertTrue(data.getErrors().isEmpty());
            limit.verify(() -> FarmAccessLimitUtils.checkLimit(eq("perf_push"), eq("api001")));
        }
    }

    @Test
    void push_partialFailure_returnsCodeTwoWithErrors() {
        when(receiveService.receive(any())).thenReturn(serviceResult(2, 1, 1, false));
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class);
             MockedStatic<FarmAccessLimitUtils> limit = mockStatic(FarmAccessLimitUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.push(pushDto(), request);

            assertEquals(2, resp.getCode());
            ApiPerfPushResponse data = (ApiPerfPushResponse) resp.getData();
            assertEquals(1, data.getErrors().size());
            assertEquals(PerfPushErrorCode.VALUE_OUT_OF_RANGE.name(), data.getErrors().get(0).getErrorCode());
        }
    }

    @Test
    void push_replay_flaggedReplayed() {
        when(receiveService.receive(any())).thenReturn(serviceResult(1, 1, 0, true));
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class);
             MockedStatic<FarmAccessLimitUtils> limit = mockStatic(FarmAccessLimitUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.push(pushDto(), request);

            assertTrue(((ApiPerfPushResponse) resp.getData()).isReplayed());
        }
    }

    @Test
    void push_batchLimit_requestLevelErrorWithoutErrorsArray() {
        when(receiveService.receive(any()))
                .thenThrow(new PerfPushRequestException(PerfPushErrorCode.BATCH_LIMIT));
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class);
             MockedStatic<FarmAccessLimitUtils> limit = mockStatic(FarmAccessLimitUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.push(pushDto(), request);

            assertEquals(0, resp.getCode());
            assertTrue(resp.getData() instanceof java.util.Map);
            assertEquals(PerfPushErrorCode.BATCH_LIMIT.name(),
                    ((java.util.Map<?, ?>) resp.getData()).get("errorCode"));
            assertEquals(PerfPushErrorCode.BATCH_LIMIT.getMessage(), resp.getMsg());
        }
    }

    @Test
    void push_rateLimited_mapsToRateCode() {
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class);
             MockedStatic<FarmAccessLimitUtils> limit = mockStatic(FarmAccessLimitUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());
            limit.when(() -> FarmAccessLimitUtils.checkLimit(anyString(), anyString()))
                    .thenThrow(new FarmAccessLimitException("bucket empty"));

            FarmResponseResult resp = controller.push(pushDto(), request);

            assertEquals(0, resp.getCode());
            assertEquals(PerfPushErrorCode.RATE_LIMITED.name(),
                    ((java.util.Map<?, ?>) resp.getData()).get("errorCode"));
        }
    }

    @Test
    void push_ipDeniedAndBadToken_classifiedSafely() {
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class);
             MockedStatic<FarmAccessLimitUtils> limit = mockStatic(FarmAccessLimitUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request))
                    .thenThrow(new RuntimeException("Invalid ip:10.0.0.99"));

            FarmResponseResult ipResp = controller.push(pushDto(), request);
            assertEquals(PerfPushErrorCode.IP_DENIED.name(),
                    ((java.util.Map<?, ?>) ipResp.getData()).get("errorCode"));
            //IP 原文不得出现在响应中
            assertFalse(ipResp.getMsg().contains("10.0.0.99"));
        }
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class);
             MockedStatic<FarmAccessLimitUtils> limit = mockStatic(FarmAccessLimitUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request))
                    .thenThrow(new RuntimeException("Invalid token:abcdef123456"));

            FarmResponseResult tokenResp = controller.push(pushDto(), request);
            assertEquals(PerfPushErrorCode.AUTH_FAILED.name(),
                    ((java.util.Map<?, ?>) tokenResp.getData()).get("errorCode"));
            //token 原文不得出现在响应中
            assertFalse(tokenResp.getMsg().contains("abcdef123456"));
        }
    }

    @Test
    void push_exceptionCarryingIpSubstring_classifiedGenericNotIpDenied() {
        //"multiple" 含 "ip" 子串：旧 contains("ip") 嗅探误判 IP 拒绝，精确短语分类后应归通用错误
        when(receiveService.receive(any()))
                .thenThrow(new RuntimeException("Result had multiple rows for regKey"));
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class);
             MockedStatic<FarmAccessLimitUtils> limit = mockStatic(FarmAccessLimitUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.push(pushDto(), request);

            assertEquals(0, resp.getCode());
            assertEquals("请求处理失败，请联系管理员", resp.getMsg());
            //perf 控制器通用异常分支保持既有形态：固定文案、不带 errorCode（与 package 域不同）
            assertEquals(null, resp.getData());
        }
    }

    @Test
    void push_unexpectedException_genericSafeMessage() {
        when(receiveService.receive(any())).thenThrow(new RuntimeException("NPE at org.farm2.perf.Secret"));
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class);
             MockedStatic<FarmAccessLimitUtils> limit = mockStatic(FarmAccessLimitUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.push(pushDto(), request);

            assertEquals(0, resp.getCode());
            assertEquals("请求处理失败，请联系管理员", resp.getMsg());
            assertFalse(resp.getMsg().contains("org.farm2"));
        }
    }

    @Test
    void push_illegalArgument_returnsItsSafeMessage() {
        when(receiveService.receive(any())).thenThrow(new IllegalArgumentException("批次号不能为空"));
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class);
             MockedStatic<FarmAccessLimitUtils> limit = mockStatic(FarmAccessLimitUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.push(pushDto(), request);

            assertEquals(0, resp.getCode());
            assertEquals("批次号不能为空", resp.getMsg());
        }
    }

    @Test
    void query_success_delegatesWithLoginname() {
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());
            ApiPerfQueryDto dto = new ApiPerfQueryDto();
            dto.setRegKey("P-ik-vk");
            when(receiveService.queryApiValues(eq(dto), eq("api001")))
                    .thenReturn(new org.farm2.tools.db.DataResult(List.of(), 0));

            FarmResponseResult resp = controller.query(dto, request);

            assertEquals(1, resp.getCode());
            assertNotNull(resp.getData());
        }
    }

    @Test
    void queryRegisters_success_delegatesWithLoginname() {
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());
            ApiPerfRegisterQueryDto dto = new ApiPerfRegisterQueryDto();
            dto.setRegName("CRM");
            when(receiveService.queryApiRegisters(eq(dto), eq("api001")))
                    .thenReturn(new org.farm2.tools.db.DataResult(List.of(), 0));

            FarmResponseResult resp = controller.queryRegisters(dto, request);

            assertEquals(1, resp.getCode());
            assertNotNull(resp.getData());
        }
    }

    @Test
    void queryRegisters_nullBody_safeDefaultAndIpFailureClassified() {
        //空请求体兜底为空条件而非 NPE
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());
            when(receiveService.queryApiRegisters(isNull(), eq("api001")))
                    .thenReturn(new org.farm2.tools.db.DataResult(List.of(), 0));

            FarmResponseResult resp = controller.queryRegisters(null, request);

            assertEquals(1, resp.getCode());
        }
        //鉴权链路异常同样收口为安全信封，IP 原文不外泄
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request))
                    .thenThrow(new RuntimeException("Invalid ip:10.0.0.99"));

            FarmResponseResult resp = controller.queryRegisters(new ApiPerfRegisterQueryDto(), request);

            assertEquals(0, resp.getCode());
            assertFalse(resp.getMsg().contains("10.0.0.99"));
        }
    }
}
