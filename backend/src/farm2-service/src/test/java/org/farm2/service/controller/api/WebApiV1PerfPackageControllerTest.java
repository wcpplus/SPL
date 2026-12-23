package org.farm2.service.controller.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.farm2.files.utils.FileDownloadUtils;
import org.farm2.luser.domain.LocalUser;
import org.farm2.perf.constant.PerfPackageApiErrorCode;
import org.farm2.perf.dto.api.ApiPerfPackageValidateResponse;
import org.farm2.perf.dto.package_dto.PerfPackageImportPreviewDto;
import org.farm2.perf.service.impl.PerfPackageImportService;
import org.farm2.perf.utils.PerfPackageGuideDocument;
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
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 方案包开放校验接口控制器单测：成功调用恒 code=1（含坏包 errors[] 场景）、
 * 请求级失败 code=0 带 errorCode，以及鉴权/异常响应不泄露 token、IP、异常原文。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WebApiV1PerfPackageControllerTest {

    @Mock
    private PerfPackageImportService importService;
    @Mock
    private FileDownloadUtils fileDownloadUtils;
    @Mock
    private HttpServletRequest request;

    private WebApiV1PerfPackageController controller;

    @BeforeEach
    void setUp() {
        controller = new WebApiV1PerfPackageController(importService, fileDownloadUtils, new ObjectMapper());
    }

    private LocalUser apiUser() {
        LocalUser user = new LocalUser();
        user.setLoginname("api001");
        return user;
    }

    private PerfPackageImportPreviewDto preview(boolean canImport) {
        PerfPackageImportPreviewDto dto = new PerfPackageImportPreviewDto();
        dto.setCanImport(canImport);
        dto.setFormatVersion(1);
        dto.setSourceProkey("pro_demo");
        dto.setSourceName("演示项目");
        dto.setProkeyConflict(false);
        if (canImport) {
            dto.setWarnings(List.of("引用项目「other_pro」在目标库不存在，对应引用行将跳过"));
        } else {
            dto.setErrors(List.of("单元「u002」类型 7 不是 v1 支持的 1/2/6 型"));
            dto.setErrorCodes(List.of("PKG_EVALTYPE_UNSUPPORTED"));
        }
        PerfPackageImportPreviewDto.Summary s = dto.getSummary();
        s.setGroups(2);
        s.setRaterGroups(1);
        s.setGitems(3);
        s.setUnits(2);
        s.setIndicatorsNew(3);
        s.setIndicatorsReused(1);
        s.setTestDataSets(0);
        return dto;
    }

    @Test
    void validate_validPackage_codeOneWithMappedResponse() {
        when(importService.preview(any())).thenReturn(preview(true));
        String body = "{\"manifest\":{\"formatVersion\":1}}";
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.validate(body, request);

            assertEquals(1, resp.getCode());
            ApiPerfPackageValidateResponse data =
                    assertInstanceOf(ApiPerfPackageValidateResponse.class, resp.getData());
            assertTrue(data.isCanImport());
            assertEquals(1, data.getFormatVersion());
            assertEquals("pro_demo", data.getSourceProkey());
            assertEquals(2, data.getSummary().getGroups());
            assertEquals(3, data.getSummary().getGitems());
            assertEquals(1, data.getSummary().getIndicatorsReused());
            assertEquals(1, data.getWarnings().size());
            assertTrue(data.getErrors().isEmpty());
            assertTrue(data.getErrorCodes().isEmpty());
            //原始 JSON 按 UTF-8 原样转交，校验口径与文件导入一致
            verify(importService).preview(body.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void validate_badPackage_stillCodeOneWithErrors() {
        when(importService.preview(any())).thenReturn(preview(false));
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.validate("{bad}", request);

            //调用本身成功，坏包结论在 data.errors[] 而非请求级失败
            assertEquals(1, resp.getCode());
            ApiPerfPackageValidateResponse data =
                    assertInstanceOf(ApiPerfPackageValidateResponse.class, resp.getData());
            assertFalse(data.isCanImport());
            assertEquals(1, data.getErrors().size());
            assertTrue(data.getErrors().get(0).contains("1/2/6"));
            //机器码与中文清单等长同序
            assertEquals(data.getErrors().size(), data.getErrorCodes().size());
            assertEquals(List.of("PKG_EVALTYPE_UNSUPPORTED"), data.getErrorCodes());
        }
    }

    @Test
    void validate_blankBody_requestLevelEmptyBody() {
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.validate("   ", request);

            assertEquals(0, resp.getCode());
            assertEquals(PerfPackageApiErrorCode.EMPTY_BODY.name(),
                    ((java.util.Map<?, ?>) resp.getData()).get("errorCode"));
        }
    }

    @Test
    void validate_nullBody_requestLevelEmptyBody() {
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            //null 入参覆盖空请求体；HttpMessageNotReadableException 由 Spring 入口抛出走同一错误码分支
            FarmResponseResult resp = controller.validate(null, request);
            assertEquals(0, resp.getCode());
            assertEquals(PerfPackageApiErrorCode.EMPTY_BODY.name(),
                    ((java.util.Map<?, ?>) resp.getData()).get("errorCode"));
        }
    }

    @Test
    void validate_ipDeniedAndBadToken_classifiedSafely() {
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request))
                    .thenThrow(new RuntimeException("Invalid ip:10.0.0.99"));

            FarmResponseResult ipResp = controller.validate("{}", request);
            assertEquals(PerfPackageApiErrorCode.IP_DENIED.name(),
                    ((java.util.Map<?, ?>) ipResp.getData()).get("errorCode"));
            assertFalse(ipResp.getMsg().contains("10.0.0.99"));
        }
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request))
                    .thenThrow(new RuntimeException("Invalid token:TOKEN-secret123"));

            FarmResponseResult tokenResp = controller.validate("{}", request);
            assertEquals(PerfPackageApiErrorCode.AUTH_FAILED.name(),
                    ((java.util.Map<?, ?>) tokenResp.getData()).get("errorCode"));
            assertFalse(tokenResp.getMsg().contains("TOKEN-secret123"));
        }
    }

    @Test
    void validate_unexpectedException_genericSafeMessage() {
        when(importService.preview(any())).thenThrow(new RuntimeException("db password=root leaked"));
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            FarmResponseResult resp = controller.validate("{}", request);

            assertEquals(0, resp.getCode());
            assertEquals(PerfPackageApiErrorCode.INTERNAL_ERROR.name(),
                    ((java.util.Map<?, ?>) resp.getData()).get("errorCode"));
            assertFalse(resp.getMsg().contains("password"));
        }
    }

    @Test
    void guide_authenticated_streamsClasspathMarkdown() throws Exception {
        when(fileDownloadUtils.getFileNameByUTF8(anyString())).thenReturn("perf-package-v1-guide.md");
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            controller.downloadGuide(request, response);

            //输出与类路径说明书完全一致的字节，Content-Type/长度/附件头齐全
            assertArrayEquals(PerfPackageGuideDocument.loadBytes(), response.getContentAsByteArray());
            assertTrue(response.getContentType().contains("text/markdown"));
            assertEquals(PerfPackageGuideDocument.loadBytes().length, response.getContentLength());
            String disposition = response.getHeader("Content-Disposition");
            assertTrue(disposition.contains("attachment"));
            assertTrue(disposition.contains("perf-package-v1-guide.md"));
        }
    }

    @Test
    void guide_badToken_safeJsonEnvelopeWithoutLeakingToken() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request))
                    .thenThrow(new RuntimeException("Invalid token:TOKEN-secret123"));

            //异常在控制器内收口：不向上抛，响应改写为脱敏 JSON 信封，原始令牌不得出现在报文里
            controller.downloadGuide(request, response);

            String out = response.getContentAsString();
            assertTrue(response.getContentType().contains("application/json"));
            assertTrue(out.contains(PerfPackageApiErrorCode.AUTH_FAILED.name()));
            assertFalse(out.contains("TOKEN-secret123"));
            verify(fileDownloadUtils, never()).getFileNameByUTF8(anyString());
        }
    }

    @Test
    void guide_ipDenied_safeJsonEnvelopeWithoutLeakingIp() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request))
                    .thenThrow(new RuntimeException("Invalid ip:10.0.0.99"));

            controller.downloadGuide(request, response);

            String out = response.getContentAsString();
            assertTrue(out.contains(PerfPackageApiErrorCode.IP_DENIED.name()));
            assertFalse(out.contains("10.0.0.99"));
        }
    }
}
