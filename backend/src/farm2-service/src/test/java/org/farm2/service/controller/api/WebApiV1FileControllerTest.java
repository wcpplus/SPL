package org.farm2.service.controller.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.FileDownloadUtils;
import org.farm2.luser.domain.LocalUser;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.skc.domain.SkcKnowFile;
import org.farm2.skc.service.SkcKnowFileServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 附件开放下载接口控制器单测：所有失败路径在控制器内收口为 HTTP 200 + code=0 的脱敏 JSON 信封，
 * 不回显 token/IP/fileId/登录名/服务器路径；附件不存在与无权限同文案（防枚举探测）；
 * 成功路径按文件大小走普通下载或 Range 分段下载。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WebApiV1FileControllerTest {

    private static final String FILE_ID = "FILE-SECRET-1";
    private static final String FORBIDDEN_MSG = "附件不存在或无下载权限";
    private static final String AUTH_FAIL_MSG = "令牌校验失败或来源 IP 未授权";
    private static final String INTERNAL_FAIL_MSG = "附件下载失败，请稍后重试";

    @Mock
    private ResourceFileServiceInter resourceFileService;
    @Mock
    private SkcKnowFileServiceInter skcKnowFileService;
    @Mock
    private SkcPermissionServiceInter skcPermissionService;
    @Mock
    private FarmUserServiceInter farmUserService;
    @Mock
    private FileDownloadUtils fileDownloadUtils;
    @Mock
    private HttpServletRequest request;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private WebApiV1FileController controller;

    @BeforeEach
    void setUp() {
        controller = new WebApiV1FileController();
        ReflectionTestUtils.setField(controller, "resourceFileServiceImpl", resourceFileService);
        ReflectionTestUtils.setField(controller, "skcKnowFileServiceImpl", skcKnowFileService);
        ReflectionTestUtils.setField(controller, "skcPermissionServiceImpl", skcPermissionService);
        ReflectionTestUtils.setField(controller, "farmUserService", farmUserService);
        ReflectionTestUtils.setField(controller, "fileDownloadUtils", fileDownloadUtils);
        ReflectionTestUtils.setField(controller, "objectMapper", objectMapper);
    }

    private LocalUser apiUser() {
        LocalUser user = new LocalUser();
        user.setLoginname("api001");
        return user;
    }

    private ResourceFile resourceFile(Long size) {
        ResourceFile file = new ResourceFile();
        file.setId(FILE_ID);
        file.setTitle("机密附件.pdf");
        file.setFilesize(size);
        return file;
    }

    private FarmUserContext userContext() {
        FarmUserContext context = new FarmUserContext();
        context.setLoginname("api001");
        return context;
    }

    private SkcKnowFile binding(String knowId) {
        SkcKnowFile binding = new SkcKnowFile();
        binding.setFileid(FILE_ID);
        binding.setKnowid(knowId);
        return binding;
    }

    private JsonNode safeEnvelope(MockHttpServletResponse response) throws Exception {
        assertEquals(200, response.getStatus());
        assertTrue(response.getContentType().contains("application/json"));
        return objectMapper.readTree(response.getContentAsByteArray());
    }

    @Test
    void download_orphanFile_noBindings_safeJsonEnvelope() throws Exception {
        when(resourceFileService.getResourceFileById(FILE_ID, true)).thenReturn(resourceFile(1024L));
        when(farmUserService.getUserByLoginName("api001", true)).thenReturn(userContext());
        // 孤儿附件：不挂在任何知识上
        when(skcKnowFileService.getSkcKnowFiles(any())).thenReturn(List.of());

        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            controller.download(FILE_ID, request, response);

            JsonNode node = safeEnvelope(response);
            assertEquals(0, node.path("code").asInt());
            assertEquals(FORBIDDEN_MSG, node.path("msg").asText());
            assertTrue(node.path("data").isNull());
            // fileId 不得回显，且不触发任何流输出
            assertFalse(response.getContentAsString().contains(FILE_ID));
            verify(fileDownloadUtils, never()).simpleDownloadFile(
                    any(), anyString(), anyString(), any(), anyBoolean());
        }
    }

    @Test
    void download_boundButNotReadable_safeJsonEnvelope() throws Exception {
        when(resourceFileService.getResourceFileById(FILE_ID, true)).thenReturn(resourceFile(1024L));
        when(farmUserService.getUserByLoginName("api001", true)).thenReturn(userContext());
        when(skcKnowFileService.getSkcKnowFiles(any())).thenReturn(List.of(binding("know-1")));
        // 用户可读知识集合与附件挂载知识无交集
        when(skcPermissionService.getUserReadKnowids("api001", true)).thenReturn(Set.of("know-9"));

        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            controller.download(FILE_ID, request, response);

            JsonNode node = safeEnvelope(response);
            assertEquals(0, node.path("code").asInt());
            assertEquals(FORBIDDEN_MSG, node.path("msg").asText());
            assertFalse(response.getContentAsString().contains(FILE_ID));
            verify(fileDownloadUtils, never()).rangeStreamDownloadFile(
                    any(), any(), any(), anyString(), anyString());
        }
    }

    @Test
    void download_fileNotFound_sameEnvelopeAsForbidden_antiEnumeration() throws Exception {
        when(resourceFileService.getResourceFileById(FILE_ID, true)).thenReturn(null);

        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            controller.download(FILE_ID, request, response);

            // 与无权限完全同文案，调用方无法区分 fileId 是否存在，报文不含 fileId
            JsonNode node = safeEnvelope(response);
            assertEquals(0, node.path("code").asInt());
            assertEquals(FORBIDDEN_MSG, node.path("msg").asText());
            assertFalse(response.getContentAsString().contains(FILE_ID));
            verify(farmUserService, never()).getUserByLoginName(anyString(), anyBoolean());
        }
    }

    @Test
    void download_invalidApiUser_safeEnvelopeWithoutLoginName() throws Exception {
        when(resourceFileService.getResourceFileById(FILE_ID, true)).thenReturn(resourceFile(1024L));
        when(farmUserService.getUserByLoginName("api001", true)).thenReturn(null);

        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            controller.download(FILE_ID, request, response);

            JsonNode node = safeEnvelope(response);
            assertEquals(0, node.path("code").asInt());
            assertEquals(AUTH_FAIL_MSG, node.path("msg").asText());
            assertFalse(response.getContentAsString().contains("api001"));
        }
    }

    @Test
    void download_badToken_jsonEnvelopeWithoutLeakingToken() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request))
                    .thenThrow(new RuntimeException("Invalid token:TOKEN-secret123"));

            controller.download(FILE_ID, request, response);

            JsonNode node = safeEnvelope(response);
            assertEquals(0, node.path("code").asInt());
            assertEquals(AUTH_FAIL_MSG, node.path("msg").asText());
            assertFalse(response.getContentAsString().contains("TOKEN-secret123"));
            verify(resourceFileService, never()).getResourceFileById(anyString(), anyBoolean());
        }
    }

    @Test
    void download_ipDenied_jsonEnvelopeWithoutLeakingIp() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request))
                    .thenThrow(new RuntimeException("Invalid ip:10.0.0.99"));

            controller.download(FILE_ID, request, response);

            JsonNode node = safeEnvelope(response);
            assertEquals(0, node.path("code").asInt());
            assertEquals(AUTH_FAIL_MSG, node.path("msg").asText());
            assertFalse(response.getContentAsString().contains("10.0.0.99"));
        }
    }

    @Test
    void download_missingAuthorizationHeader_classifiedAsAuthFailure() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request))
                    .thenThrow(new RuntimeException("Missing or invalid Authorization header"));

            controller.download(FILE_ID, request, response);

            JsonNode node = safeEnvelope(response);
            assertEquals(0, node.path("code").asInt());
            assertEquals(AUTH_FAIL_MSG, node.path("msg").asText());
        }
    }

    @Test
    void download_smallFile_usesSimpleStream() throws Exception {
        File temp = File.createTempFile("spl-dl-small", ".pdf");
        temp.deleteOnExit();
        when(resourceFileService.getResourceFileById(FILE_ID, true)).thenReturn(resourceFile(1024L));
        when(farmUserService.getUserByLoginName("api001", true)).thenReturn(userContext());
        when(skcKnowFileService.getSkcKnowFiles(any())).thenReturn(List.of(binding("know-1")));
        when(skcPermissionService.getUserReadKnowids("api001", true)).thenReturn(Set.of("know-1"));
        when(resourceFileService.getFile(any(ResourceFile.class))).thenReturn(temp);

        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            controller.download(FILE_ID, request, response);

            verify(fileDownloadUtils).simpleDownloadFile(
                    same(temp), eq("机密附件.pdf"), eq("application/octet-stream"), same(response), eq(true));
            verify(fileDownloadUtils, never()).rangeStreamDownloadFile(
                    any(), any(), any(), anyString(), anyString());
        }
    }

    @Test
    void download_largeFile_usesRangeStream() throws Exception {
        File temp = File.createTempFile("spl-dl-large", ".pdf");
        temp.deleteOnExit();
        when(resourceFileService.getResourceFileById(FILE_ID, true))
                .thenReturn(resourceFile(104857601L));
        when(farmUserService.getUserByLoginName("api001", true)).thenReturn(userContext());
        when(skcKnowFileService.getSkcKnowFiles(any())).thenReturn(List.of(binding("know-1")));
        when(skcPermissionService.getUserReadKnowids("api001", true)).thenReturn(Set.of("know-1"));
        when(resourceFileService.getFile(any(ResourceFile.class))).thenReturn(temp);

        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            controller.download(FILE_ID, request, response);

            verify(fileDownloadUtils).rangeStreamDownloadFile(
                    same(request), same(response), same(temp), eq("机密附件.pdf"), eq("application/octet-stream"));
            verify(fileDownloadUtils, never()).simpleDownloadFile(
                    any(), anyString(), anyString(), any(), anyBoolean());
        }
    }

    @Test
    void download_streamThrowsUnexpected_genericEnvelopeWithoutServerPath() throws Exception {
        when(resourceFileService.getResourceFileById(FILE_ID, true)).thenReturn(resourceFile(1024L));
        when(farmUserService.getUserByLoginName("api001", true)).thenReturn(userContext());
        when(skcKnowFileService.getSkcKnowFiles(any())).thenReturn(List.of(binding("know-1")));
        when(skcPermissionService.getUserReadKnowids("api001", true)).thenReturn(Set.of("know-1"));
        when(resourceFileService.getFile(any(ResourceFile.class)))
                .thenThrow(new RuntimeException("D:/secret/path/" + FILE_ID + ".pdf not found"));

        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            controller.download(FILE_ID, request, response);

            JsonNode node = safeEnvelope(response);
            assertEquals(0, node.path("code").asInt());
            assertEquals(INTERNAL_FAIL_MSG, node.path("msg").asText());
            String out = response.getContentAsString();
            assertFalse(out.contains("secret"));
            assertFalse(out.contains(FILE_ID));
        }
    }

    @Test
    void download_internalErrorMessageContainsIpLikeWord_notMisclassifiedAsAuth() throws Exception {
        // "multiple"/"zip" 都含 "ip" 子串，但不是鉴权链三类固定前缀，必须走内部异常兜底而非鉴权文案
        when(resourceFileService.getResourceFileById(FILE_ID, true))
                .thenThrow(new RuntimeException("multiple rows found in zip archive"));

        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser());

            controller.download(FILE_ID, request, response);

            JsonNode node = safeEnvelope(response);
            assertEquals(0, node.path("code").asInt());
            assertEquals(INTERNAL_FAIL_MSG, node.path("msg").asText());
            assertFalse(response.getContentAsString().contains("multiple"));
            assertFalse(response.getContentAsString().contains("zip"));
        }
    }
}
