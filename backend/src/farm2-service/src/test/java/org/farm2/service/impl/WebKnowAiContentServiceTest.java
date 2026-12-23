package org.farm2.service.impl;

import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WebKnowAiContentServiceTest {

    @Test
    void 无附件权限时AI背景只读知识正文() {
        SkcKnowServiceInter knowService = mock(SkcKnowServiceInter.class);
        WebPermissionService permissionService = mock(WebPermissionService.class);
        WebKnowAiContentService service = service(knowService, permissionService);
        SkcKnow know = know(knowService);
        when(permissionService.canReadAttachments("K1")).thenReturn(false);

        String content = service.getKnowContentForAi("K1");

        assertTrue(content.contains("知识正文"), content);
        verify(knowService, never()).getKnowFiles(anyString(), anyString());
    }

    @Test
    void 双参开关为true时服务内部仍强制校验附件权限() {
        SkcKnowServiceInter knowService = mock(SkcKnowServiceInter.class);
        WebPermissionService permissionService = mock(WebPermissionService.class);
        WebKnowAiContentService service = service(knowService, permissionService);
        know(knowService);
        when(permissionService.canReadAttachments("K1")).thenReturn(false);

        service.getKnowContentForAi("K1", true);

        verify(permissionService).canReadAttachments("K1");
        verify(knowService, never()).getKnowFiles(anyString(), anyString());
    }

    @Test
    void 附件权限判定异常时失败关闭() {
        SkcKnowServiceInter knowService = mock(SkcKnowServiceInter.class);
        WebPermissionService permissionService = mock(WebPermissionService.class);
        WebKnowAiContentService service = service(knowService, permissionService);
        know(knowService);
        when(permissionService.canReadAttachments("K1")).thenThrow(new IllegalStateException("cache down"));

        String content = service.getKnowContentForAi("K1", true);

        assertTrue(content.contains("知识正文"), content);
        verify(knowService, never()).getKnowFiles(anyString(), anyString());
    }

    private static WebKnowAiContentService service(SkcKnowServiceInter knowService,
                                                   WebPermissionService permissionService) {
        WebKnowAiContentService service = new WebKnowAiContentService();
        ReflectionTestUtils.setField(service, "skcKnowServiceImpl", knowService);
        ReflectionTestUtils.setField(service, "webPermissionService", permissionService);
        ReflectionTestUtils.setField(service, "farmParameter", mock(FarmParameterInter.class));
        return service;
    }

    private static SkcKnow know(SkcKnowServiceInter knowService) {
        SkcKnow know = new SkcKnow();
        know.setId("K1");
        when(knowService.getSkcKnowById("K1")).thenReturn(know);
        when(knowService.getKnowText(know, true)).thenReturn("<p>知识正文</p>");
        return know;
    }
}
