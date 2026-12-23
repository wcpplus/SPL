package org.farm2.aiflow.service.impl;

import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.model.AiAppRunResult;
import org.farm2.aiflow.app.paras.enums.JsonParamFieldType;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.aiflow.service.AiflowAppComponentServiceInter;
import org.farm2.aiflow.service.AiflowAppServiceInter;
import org.farm2.aiflow.config.AiExecutorConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * runSync 同步入口测试：无头执行不 NPE、取最终文本、槽位输入装配、超时取消、异常上抛。
 * 节点统一使用真实静态组件 APPCOM-SYS-SEND-MSG（无外部 IO），其参数默认值在 getParams 中预置。
 */
class FarmAiAppRunnerRunSyncTest {

    private ThreadPoolExecutor executor;
    private FarmAiAppRunnerImpl runner;

    private static String sendNode() {
        return """
                {"id":"A","data":{"title":"输出","type":"APPCOM-SYS-SEND-MSG","appId":"nodeapp"}}
                """;
    }

    private static String flowJson() {
        return """
                {"nodes":[{"id":"start","data":{}},%s],"edges":[{"source":"start","target":"A","data":{}}]}
                """.formatted(sendNode());
    }

    @BeforeEach
    void setUp() {
        executor = new AiExecutorConfig().aiNodeSyncExecutor();

        AiflowAppServiceInter appService = mock(AiflowAppServiceInter.class);
        AiflowApp app = new AiflowApp();
        app.setFlowjson(flowJson());
        when(appService.getAppByKey(anyString())).thenReturn(app);

        runner = new FarmAiAppRunnerImpl();
        ReflectionTestUtils.setField(runner, "aiflowAppServiceImpl", appService);
        ReflectionTestUtils.setField(runner, "aiNodeSyncExecutor", executor);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    private void useParams(JsonParamFieldModel... fields) {
        AiflowAppComponentServiceInter componentService = mock(AiflowAppComponentServiceInter.class);
        lenient().when(componentService.getParams(anyString())).thenReturn(List.of(fields));
        ReflectionTestUtils.setField(runner, "aiflowAppComponentServiceImpl", componentService);
    }

    @Test
    void runSyncReturnsFinalTextWithoutNpe() {
        //send_msg 预置 JSON 文本，var_cover=MSG_BACK_MSG；无间隔快速走完
        useParams(
                JsonParamFieldModel.getInstance("output_interval", "间隔", JsonParamFieldType.NUMBER, 0),
                JsonParamFieldModel.getInstance("msg_type", "类型", JsonParamFieldType.SELECT, "USER_MSG"),
                JsonParamFieldModel.getInstance("send_msg", "内容", JsonParamFieldType.TEXTAREA,
                        "{\"riskLevel\":\"高\",\"score\":87}"),
                JsonParamFieldModel.getInstance("var_cover", "覆盖变量", JsonParamFieldType.SELECT,
                        "MSG_BACK_MSG"));

        AiAppRunResult result = runner.runSync("APP_KEY", Map.of(), 30);

        assertEquals("{\"riskLevel\":\"高\",\"score\":87}", result.getText());
        assertTrue(result.getCostMs() >= 0);
    }

    @Test
    void runSyncLoadsSlotInputs() {
        //var_source=MSG_FROM_USER：把槽位输入经 var_cover 写回 MSG_BACK_MSG
        useParams(
                JsonParamFieldModel.getInstance("output_interval", "间隔", JsonParamFieldType.NUMBER, 0),
                JsonParamFieldModel.getInstance("msg_type", "类型", JsonParamFieldType.SELECT, "USER_MSG"),
                JsonParamFieldModel.getInstance("send_msg", "内容", JsonParamFieldType.TEXTAREA, ""),
                JsonParamFieldModel.getInstance("var_source", "来源变量", JsonParamFieldType.SELECT,
                        "MSG_FROM_USER"),
                JsonParamFieldModel.getInstance("var_cover", "覆盖变量", JsonParamFieldType.SELECT,
                        "MSG_BACK_MSG"));

        AiAppRunResult result = runner.runSync("APP_KEY",
                Map.of("MSG_FROM_USER", "请做风险判断"), 30);

        assertEquals("请做风险判断", result.getText());
    }

    @Test
    void runSyncThrowsOnTimeout() {
        //长文本 + 10ms 间隔（总阻塞被组件摊薄至约 1.8s），整体超时 1 秒
        String longText = "x".repeat(250);
        useParams(
                JsonParamFieldModel.getInstance("output_interval", "间隔", JsonParamFieldType.NUMBER, 10),
                JsonParamFieldModel.getInstance("msg_type", "类型", JsonParamFieldType.SELECT, "USER_MSG"),
                JsonParamFieldModel.getInstance("send_msg", "内容", JsonParamFieldType.TEXTAREA, longText),
                JsonParamFieldModel.getInstance("var_cover", "覆盖变量", JsonParamFieldType.SELECT, "NONE"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> runner.runSync("APP_KEY", Map.of(), 1));
        assertTrue(ex.getMessage().contains("超时"), "应报整体超时，实际：" + ex.getMessage());
    }

    @Test
    void runSyncPropagatesComponentException() {
        //非法 msg_type：组件内部枚举解析失败并上抛
        useParams(
                JsonParamFieldModel.getInstance("output_interval", "间隔", JsonParamFieldType.NUMBER, 0),
                JsonParamFieldModel.getInstance("msg_type", "类型", JsonParamFieldType.SELECT, "NOT_A_TYPE"),
                JsonParamFieldModel.getInstance("send_msg", "内容", JsonParamFieldType.TEXTAREA, "hi"),
                JsonParamFieldModel.getInstance("var_cover", "覆盖变量", JsonParamFieldType.SELECT, "NONE"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> runner.runSync("APP_KEY", Map.of(), 30));
        assertTrue(ex.getMessage().contains("智能组件执行失败"),
                "应原样上抛组件异常，实际：" + ex.getMessage());
    }

    @Test
    void runSyncRejectsIllegalArguments() {
        assertThrows(IllegalArgumentException.class,
                () -> runner.runSync(" ", Map.of(), 30));
        assertThrows(IllegalArgumentException.class,
                () -> runner.runSync("APP_KEY", Map.of(), 0));
    }
}
