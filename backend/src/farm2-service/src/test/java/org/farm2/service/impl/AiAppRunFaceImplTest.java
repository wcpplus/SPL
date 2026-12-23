package org.farm2.service.impl;

import org.farm2.aiflow.app.model.AiAppRunResult;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.aiflow.service.AiflowAppServiceInter;
import org.farm2.aiflow.service.AiDirectChatServiceInter;
import org.farm2.aiflow.service.FarmAiAppRunnerInter;
import org.farm2.flow.face.AiNodeResult;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * AiAppRunFaceImpl 适配测试：APP/CHAT 转调与结果结构转换、appExists 口径。
 */
class AiAppRunFaceImplTest {

    private final FarmAiAppRunnerInter appRunner = mock(FarmAiAppRunnerInter.class);
    private final AiDirectChatServiceInter directChat = mock(AiDirectChatServiceInter.class);
    private final AiflowAppServiceInter appService = mock(AiflowAppServiceInter.class);

    private AiAppRunFaceImpl face() {
        AiAppRunFaceImpl face = new AiAppRunFaceImpl();
        ReflectionTestUtils.setField(face, "farmAiAppRunner", appRunner);
        ReflectionTestUtils.setField(face, "aiDirectChatService", directChat);
        ReflectionTestUtils.setField(face, "aiflowAppService", appService);
        return face;
    }

    @Test
    void runAppDelegatesAndConverts() {
        Map<String, String> slots = Map.of("MSG_FROM_USER", "问题");
        when(appRunner.runSync("APPKEY", slots, 30L))
                .thenReturn(new AiAppRunResult("{\"a\":1}", "输入", "{\"a\":1}", 1200L));

        AiNodeResult result = face().runApp("APPKEY", slots, 30);

        assertEquals("{\"a\":1}", result.getText());
        assertEquals("输入", result.getModelInput());
        assertEquals("{\"a\":1}", result.getModelOutput());
        assertEquals(1200L, result.getCostMs());
    }

    @Test
    void runChatDelegatesAndConverts() {
        when(directChat.chat("client-1", "系统", "问题", 30L))
                .thenReturn(new AiAppRunResult("通过", "输入", "通过", 800L));

        AiNodeResult result = face().runChat("client-1", "系统", "问题", 30);

        assertEquals("通过", result.getText());
        assertEquals(800L, result.getCostMs());
    }

    @Test
    void nullResultConvertsToEmptyDto() {
        when(appRunner.runSync(any(), any(), anyLong())).thenReturn(null);

        AiNodeResult result = face().runApp("APPKEY", Map.of(), 30);

        assertNull(result.getText());
        assertEquals(0L, result.getCostMs());
    }

    @Test
    void appExistsChecksAppByKey() {
        when(appService.getAppByKey("APPKEY")).thenReturn(new AiflowApp());

        assertTrue(face().appExists("APPKEY"));
        assertFalse(face().appExists(" "));
        verify(appService).getAppByKey("APPKEY");
    }
}
