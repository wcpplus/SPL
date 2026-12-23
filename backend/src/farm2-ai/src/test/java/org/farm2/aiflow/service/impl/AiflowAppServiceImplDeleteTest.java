package org.farm2.aiflow.service.impl;

import org.farm2.aiflow.app.face.FlowAppReferenceFace;
import org.farm2.aiflow.dao.AiflowAppComponentDao;
import org.farm2.aiflow.dao.AiflowAppDao;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.files.service.ResourceFileServiceInter;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

/**
 * AiflowAppServiceImpl 删除：B.8 悬空删除拦截（被流程 AI 节点引用时拒绝）。
 */
class AiflowAppServiceImplDeleteTest {

    private static final String APP_DB_ID = "db1";

    private AiflowApp app() {
        AiflowApp app = new AiflowApp();
        app.setId(APP_DB_ID);
        app.setName("风险评审");
        app.setKeyid("APP_RISK");
        return app;
    }

    private AiflowAppServiceImpl service(FlowAppReferenceFace face) {
        AiflowAppDao appDao = mock(AiflowAppDao.class);
        when(appDao.findById(APP_DB_ID)).thenReturn(app());
        AiflowAppServiceImpl service = new AiflowAppServiceImpl();
        ReflectionTestUtils.setField(service, "aiflowAppDao", appDao);
        ReflectionTestUtils.setField(service, "aiflowAppComponentDao",
                mock(AiflowAppComponentDao.class));
        ReflectionTestUtils.setField(service, "resourceFileServiceImpl",
                mock(ResourceFileServiceInter.class));
        if (face != null) {
            ReflectionTestUtils.setField(service, "flowAppReferenceFace", face);
        }
        return service;
    }

    @Test
    void referencedAppDeleteBlocked() {
        FlowAppReferenceFace face = mock(FlowAppReferenceFace.class);
        when(face.findReferences("APP_RISK")).thenReturn(List.of(
                new FlowAppReferenceFace.Reference("审批流程", "AI 评审", "已发布")));

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service(face).delAiflowApp(APP_DB_ID));

        //消息含应用名/引用流程/节点，提示先改流程
        assertTrue(e.getMessage().contains("风险评审"), e.getMessage());
        assertTrue(e.getMessage().contains("审批流程"), e.getMessage());
        assertTrue(e.getMessage().contains("AI 评审"), e.getMessage());
    }

    @Test
    void unreferencedAppDeleted() {
        AiflowAppDao appDao = mock(AiflowAppDao.class);
        when(appDao.findById(APP_DB_ID)).thenReturn(app());
        FlowAppReferenceFace face = mock(FlowAppReferenceFace.class);
        when(face.findReferences("APP_RISK")).thenReturn(List.of());

        AiflowAppServiceImpl service = new AiflowAppServiceImpl();
        ReflectionTestUtils.setField(service, "aiflowAppDao", appDao);
        ReflectionTestUtils.setField(service, "aiflowAppComponentDao",
                mock(AiflowAppComponentDao.class));
        ReflectionTestUtils.setField(service, "resourceFileServiceImpl",
                mock(ResourceFileServiceInter.class));
        ReflectionTestUtils.setField(service, "flowAppReferenceFace", face);

        assertDoesNotThrow(() -> service.delAiflowApp(APP_DB_ID));
        verify(appDao).deleteById(APP_DB_ID);
    }

    @Test
    void faceAbsentDoesNotBlock() {
        //face 未接入（null）：跳过拦截，正常删除
        AiflowAppDao appDao = mock(AiflowAppDao.class);
        when(appDao.findById(APP_DB_ID)).thenReturn(app());
        AiflowAppServiceImpl service = new AiflowAppServiceImpl();
        ReflectionTestUtils.setField(service, "aiflowAppDao", appDao);
        ReflectionTestUtils.setField(service, "aiflowAppComponentDao",
                mock(AiflowAppComponentDao.class));
        ReflectionTestUtils.setField(service, "resourceFileServiceImpl",
                mock(ResourceFileServiceInter.class));

        assertDoesNotThrow(() -> service.delAiflowApp(APP_DB_ID));
        verify(appDao).deleteById(APP_DB_ID);
    }
}
