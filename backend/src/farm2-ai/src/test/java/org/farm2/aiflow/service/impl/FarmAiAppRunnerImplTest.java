package org.farm2.aiflow.service.impl;

import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.service.AiflowAppComponentServiceInter;
import org.farm2.aiflow.service.AiflowAppServiceInter;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * 流程运行器主循环测试：环路检测、正常终止、步数上限行为。
 * 节点统一使用 APPCOM-SYS-SEND-MSG（无外部依赖；无 emitter 时其内部发送失败按客户端断开静默处理）。
 */
class FarmAiAppRunnerImplTest {

    private AiflowAppServiceInter appServiceOf(String flowJson) {
        AiflowAppServiceInter appService = mock(AiflowAppServiceInter.class);
        AiflowApp app = new AiflowApp();
        app.setFlowjson(flowJson);
        when(appService.getAppByKey(anyString())).thenReturn(app);
        return appService;
    }

    private FarmAiAppRunnerImpl runnerWith(String flowJson) {
        FarmAiAppRunnerImpl r = new FarmAiAppRunnerImpl();
        ReflectionTestUtils.setField(r, "aiflowAppServiceImpl", appServiceOf(flowJson));
        AiflowAppComponentServiceInter componentService = mock(AiflowAppComponentServiceInter.class);
        lenient().when(componentService.getParams(anyString())).thenReturn(List.of());
        ReflectionTestUtils.setField(r, "aiflowAppComponentServiceImpl", componentService);
        return r;
    }

    private static String node(String id) {
        return """
                {"id":"%s","data":{"title":"%s","type":"APPCOM-SYS-SEND-MSG","appId":"x"}}
                """.formatted(id, id);
    }

    private static String edge(String source, String target) {
        return """
                {"source":"%s","target":"%s","data":{}}
                """.formatted(source, target);
    }

    @Test
    void cyclicFlowIsTerminatedWithClearError() {
        // start -> A -> B -> A （环路）
        String flowJson = """
                {"nodes":[{"id":"start","data":{}},%s,%s],"edges":[%s,%s,%s]}
                """.formatted(node("A"), node("B"),
                edge("start", "A"), edge("A", "B"), edge("B", "A"));
        FarmAiAppRunnerImpl r = runnerWith(flowJson);
        AiAppRunnerContext context = new AiAppRunnerContext("TEST_KEY_CYCLE");

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> r.run(context));
        assertTrue(ex.getMessage().contains("环路"), "应明确报出环路原因，实际：" + ex.getMessage());
    }

    @Test
    void linearFlowTerminatesNormally() {
        // start -> A -> B（B 无出边，到达终点）
        String flowJson = """
                {"nodes":[{"id":"start","data":{}},%s,%s],"edges":[%s,%s]}
                """.formatted(node("A"), node("B"),
                edge("start", "A"), edge("A", "B"));
        FarmAiAppRunnerImpl r = runnerWith(flowJson);
        AiAppRunnerContext context = new AiAppRunnerContext("TEST_KEY_LINEAR");

        assertDoesNotThrow(() -> r.run(context));
        // 两个节点都被执行过（轨迹中应有 2 条节点记录）
        assertEquals(2, context.getNodeRuns().size());
    }

    @Test
    void endNodeTerminatesFlow() {
        // start -> A -> end（显式 end 节点）
        String flowJson = """
                {"nodes":[{"id":"start","data":{}},%s],"edges":[%s,%s]}
                """.formatted(node("A"),
                edge("start", "A"), edge("A", "end"));
        FarmAiAppRunnerImpl r = runnerWith(flowJson);
        AiAppRunnerContext context = new AiAppRunnerContext("TEST_KEY_END");

        assertDoesNotThrow(() -> r.run(context));
        assertEquals(1, context.getNodeRuns().size());
    }
}
