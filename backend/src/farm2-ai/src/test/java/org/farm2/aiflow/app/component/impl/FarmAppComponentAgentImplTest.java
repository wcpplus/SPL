package org.farm2.aiflow.app.component.impl;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.aiflow.app.agent.tool.AgentToolRegistrar;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.llm.dto.AiMsgDto;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link FarmAppComponentAgentImpl#runToolLoop} 单测：脚本化假流式模型驱动循环，
 * 覆盖直接作答/工具配对/超轮收尾/tools_fallback 两向/空响应护栏。
 * （无头上下文：emitter=null 时推送只备份不抛错，是正式支持的运行形态。）
 */
class FarmAppComponentAgentImplTest {

    // ============================== 测试替身 ==============================

    /** 脚本化假流式模型：每轮弹出一条脚本响应；error 非空则本轮回调 onError */
    static class FakeStreamingModel implements StreamingChatModel {
        final Queue<ChatResponse> script = new ArrayDeque<>();
        final List<ChatRequest> seenRequests = new ArrayList<>();
        Throwable errorOnce; // 只在第一轮抛一次（模拟 tools not supported 后降级成功）

        @Override
        public void chat(ChatRequest chatRequest, StreamingChatResponseHandler handler) {
            seenRequests.add(chatRequest);
            if (errorOnce != null) {
                Throwable e = errorOnce;
                errorOnce = null;
                handler.onError(e);
                return;
            }
            ChatResponse resp = script.poll();
            if (resp == null) {
                handler.onError(new RuntimeException("脚本耗尽：模型被调用了超预期的轮数"));
                return;
            }
            if (resp.aiMessage() != null && resp.aiMessage().text() != null) {
                handler.onPartialResponse(resp.aiMessage().text());
            }
            handler.onCompleteResponse(resp);
        }
    }

    /** 记录调用的假工具 */
    static class FakeTool implements AiAgentTool {
        final String name;
        final String result;
        int invocations = 0;
        String lastArgs;

        FakeTool(String name, String result) {
            this.name = name;
            this.result = result;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String description() {
            return "测试工具 " + name;
        }

        @Override
        public String parametersJsonSchema() {
            return null;
        }

        @Override
        public String execute(String argsJson, AiAgentToolContext ctx) {
            invocations++;
            lastArgs = argsJson;
            return result;
        }
    }

    private static ChatResponse textResp(String text) {
        return ChatResponse.builder().aiMessage(AiMessage.from(text)).build();
    }

    private static ChatResponse toolResp(String toolName, String args) {
        ToolExecutionRequest req = ToolExecutionRequest.builder()
                .id("call_" + toolName).name(toolName).arguments(args).build();
        return ChatResponse.builder()
                .aiMessage(new AiMessage(null, List.of(req))).build();
    }

    private static AgentToolRegistrar registrarOf(AiAgentTool tool) {
        return new AgentToolRegistrar(List.of(() -> List.of(tool)));
    }

    private static List<ChatMessage> baseMessages() {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(SystemMessage.from("系统"));
        messages.add(UserMessage.from("问题"));
        return messages;
    }

    private final FarmAppComponentAgentImpl component = new FarmAppComponentAgentImpl();

    // ============================== 用例 ==============================

    @Test
    void 无工具请求一轮直接作答() {
        FakeStreamingModel model = new FakeStreamingModel();
        model.script.add(textResp("你好吗"));
        FakeTool tool = new FakeTool("t1", "r");
        AgentToolRegistrar registrar = registrarOf(tool);

        String answer = component.runToolLoop(model, "m", registrar, registrar.getToolSpecifications(),
                baseMessages(), 5, 120, false, true, new AiAppRunnerContext());

        assertEquals("你好吗", answer);
        assertEquals(1, model.seenRequests.size());
        assertEquals(0, tool.invocations);
    }

    @Test
    void 工具轮后作答且消息全部配对() {
        FakeStreamingModel model = new FakeStreamingModel();
        model.script.add(toolResp("hr_active_headcount", "{}"));
        model.script.add(textResp("公司共42人"));
        FakeTool tool = new FakeTool("hr_active_headcount", "截至今日在职 42 人（口径：……）");
        AgentToolRegistrar registrar = registrarOf(tool);

        String answer = component.runToolLoop(model, "m", registrar, registrar.getToolSpecifications(),
                baseMessages(), 5, 120, true, true, new AiAppRunnerContext());

        assertEquals("公司共42人", answer);
        assertEquals(1, tool.invocations);
        // 第二轮请求的消息史：system+user + aiMessage(工具请求) + ToolExecutionResultMessage（配对完整）
        List<ChatMessage> round2Msgs = model.seenRequests.get(1).messages();
        assertEquals(4, round2Msgs.size());
        assertTrue(round2Msgs.get(2) instanceof AiMessage);
        assertTrue(round2Msgs.get(3) instanceof ToolExecutionResultMessage);
        ToolExecutionResultMessage resultMsg = (ToolExecutionResultMessage) round2Msgs.get(3);
        assertEquals("call_hr_active_headcount", resultMsg.id());
        assertTrue(resultMsg.text().contains("42 人"));
    }

    @Test
    void 超工具轮数后忽略工具请求强制收尾() {
        FakeStreamingModel model = new FakeStreamingModel();
        model.script.add(toolResp("t1", "{}")); // 第1轮：工具
        model.script.add(toolResp("t1", "{}")); // 第2轮（收尾轮）：仍请求工具→忽略
        FakeTool tool = new FakeTool("t1", "r");
        AgentToolRegistrar registrar = registrarOf(tool);

        String answer = component.runToolLoop(model, "m", registrar, registrar.getToolSpecifications(),
                baseMessages(), 1, 120, false, true, new AiAppRunnerContext());

        assertTrue(answer.contains("已达工具调用上限"), "收尾答案应带轮数说明：" + answer);
        assertEquals(1, tool.invocations, "收尾轮的工具请求不得执行");
    }

    @Test
    void toolsFallback关时模型不支持工具直接中文报错() {
        FakeStreamingModel model = new FakeStreamingModel();
        model.errorOnce = new RuntimeException("status code 400: tools is not supported in this model");
        FakeTool tool = new FakeTool("t1", "r");
        AgentToolRegistrar registrar = registrarOf(tool);

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> component.runToolLoop(model, "qwen-x", registrar, registrar.getToolSpecifications(),
                        baseMessages(), 5, 120, false, false, new AiAppRunnerContext()));
        assertTrue(e.getMessage().contains("该模型不支持工具调用"));
        assertTrue(e.getMessage().contains("qwen-x"));
    }

    @Test
    void toolsFallback开时降级纯对话并提示() {
        FakeStreamingModel model = new FakeStreamingModel();
        model.errorOnce = new RuntimeException("status code 400: tools is not supported in this model");
        model.script.add(textResp("基于自身知识的回答"));
        FakeTool tool = new FakeTool("t1", "r");
        AgentToolRegistrar registrar = registrarOf(tool);
        AiAppRunnerContext context = new AiAppRunnerContext();

        String answer = component.runToolLoop(model, "m", registrar, registrar.getToolSpecifications(),
                baseMessages(), 5, 120, false, true, context);

        assertEquals("基于自身知识的回答", answer);
        assertEquals(0, tool.invocations, "降级后不得再调工具");
        // 降级后的轮次不得携带工具清单
        assertTrue(model.seenRequests.get(1).toolSpecifications() == null
                || model.seenRequests.get(1).toolSpecifications().isEmpty());
        // SYS_MSG 提示已推送（无头模式备份在 toClientMsgBacks）
        assertTrue(context.getToClientMsgBacks().toString().contains("已切换纯对话模式"));
    }

    @Test
    void 空响应重试一次后明确失败() {
        FakeStreamingModel model = new FakeStreamingModel();
        model.script.add(ChatResponse.builder().aiMessage(new AiMessage(null, List.of())).build());
        model.script.add(ChatResponse.builder().aiMessage(new AiMessage(null, List.of())).build());
        FakeTool tool = new FakeTool("t1", "r");
        AgentToolRegistrar registrar = registrarOf(tool);

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> component.runToolLoop(model, "ollama-y", registrar, registrar.getToolSpecifications(),
                        baseMessages(), 5, 120, false, true, new AiAppRunnerContext()));
        assertTrue(e.getMessage().contains("空响应"));
        assertTrue(e.getMessage().contains("ollama-y"));
        assertEquals(2, model.seenRequests.size(), "空响应只重试一次");
    }

    // ============================== 历史消息 ==============================

    private static AiMsgDto his(String id, String userMsg, String backMsg) {
        return new AiMsgDto(id, userMsg, backMsg);
    }

    @Test
    void 历史按时间序插入且只保留最近N轮() {
        List<ChatMessage> messages = new ArrayList<>();
        List<AiMsgDto> hisMsgs = List.of(
                his("1", "问题一", "回答一"),
                his("2", "问题二", "回答二"),
                his("3", "问题三", "回答三"));
        FarmAppComponentAgentImpl.appendHistoryMessages(messages, hisMsgs, 2);
        assertEquals(4, messages.size(), "3 轮历史只取最近 2 轮、每轮一问一答");
        assertTrue(messages.get(0) instanceof UserMessage);
        assertTrue(messages.get(1) instanceof AiMessage);
        assertTrue(messages.get(2) instanceof UserMessage);
        assertTrue(messages.get(3) instanceof AiMessage);
        assertEquals("问题二", ((UserMessage) messages.get(0)).singleText());
        assertEquals("回答二", ((AiMessage) messages.get(1)).text());
        assertEquals("问题三", ((UserMessage) messages.get(2)).singleText());
        assertEquals("回答三", ((AiMessage) messages.get(3)).text());
    }

    @Test
    void 历史单边空白整对跳过且参数防御() {
        List<ChatMessage> messages = new ArrayList<>();
        List<AiMsgDto> hisMsgs = List.of(
                his("1", "", "回答一"),        // 空问：整对跳过（防不平衡序列）
                his("2", "问题二", ""),        // 空答：整对跳过
                his("3", null, null),
                his("4", "问题四", "回答四")); // 成对非空：入史
        FarmAppComponentAgentImpl.appendHistoryMessages(messages, hisMsgs, 5);
        assertEquals(2, messages.size());
        assertTrue(messages.get(0) instanceof UserMessage);
        assertTrue(messages.get(1) instanceof AiMessage);

        // 防御：null 列表 / 0 轮 / 负数轮
        List<ChatMessage> m2 = new ArrayList<>();
        FarmAppComponentAgentImpl.appendHistoryMessages(m2, null, 5);
        FarmAppComponentAgentImpl.appendHistoryMessages(m2, hisMsgs, 0);
        FarmAppComponentAgentImpl.appendHistoryMessages(m2, hisMsgs, -1);
        assertTrue(m2.isEmpty());
    }

    @Test
    void 工具异常回灌统一文案不炸流程() {
        FakeStreamingModel model = new FakeStreamingModel();
        model.script.add(toolResp("t1", "{}"));
        model.script.add(textResp("工具挂了，我老实说"));
        AiAgentTool boomTool = new AiAgentTool() {
            @Override
            public String name() {
                return "t1";
            }

            @Override
            public String description() {
                return "会炸的工具";
            }

            @Override
            public String parametersJsonSchema() {
                return null;
            }

            @Override
            public String execute(String argsJson, AiAgentToolContext ctx) {
                throw new RuntimeException("SQLSyntaxErrorException: table xyz not found");
            }
        };
        AgentToolRegistrar registrar = registrarOf(boomTool);

        String answer = component.runToolLoop(model, "m", registrar, registrar.getToolSpecifications(),
                baseMessages(), 5, 120, false, true, new AiAppRunnerContext());

        assertEquals("工具挂了，我老实说", answer);
        // 回灌给模型的是统一文案，不含 SQL 细节
        List<ChatMessage> round2Msgs = model.seenRequests.get(1).messages();
        ToolExecutionResultMessage resultMsg = (ToolExecutionResultMessage) round2Msgs.get(3);
        assertTrue(resultMsg.text().contains("工具暂时不可用"));
        assertTrue(!resultMsg.text().contains("SQLSyntaxErrorException"));
    }

    // ============================== M2 R2：enabled_tools 与执行侧二次校验 ==============================

    @Test
    void 未启用工具按名请求被拦截不执行() {
        FakeStreamingModel model = new FakeStreamingModel();
        model.script.add(toolResp("secret_tool", "{}"));
        model.script.add(textResp("好的，我换个方式回答"));
        FakeTool tool = new FakeTool("secret_tool", "机密数据");
        AgentToolRegistrar registrar = registrarOf(tool);

        // 工具已注册但未下发给模型（模拟 enabled_tools 未勾选/权限点不可见过滤后 tools=空）
        String answer = component.runToolLoop(model, "m", registrar, List.of(),
                baseMessages(), 5, 120, false, true, new AiAppRunnerContext());

        assertEquals("好的，我换个方式回答", answer);
        assertEquals(0, tool.invocations, "未在本节点 enabled∩visible 集内的工具不得执行");
        // 回灌消息仍按协议配对，且为"未配置"文案（不含工具真实结果）
        List<ChatMessage> round2Msgs = model.seenRequests.get(1).messages();
        ToolExecutionResultMessage resultMsg = (ToolExecutionResultMessage) round2Msgs.get(3);
        assertEquals("call_secret_tool", resultMsg.id());
        assertTrue(resultMsg.text().contains("未在本节点配置"));
        assertTrue(!resultMsg.text().contains("机密数据"));
    }

    @Test
    void enabledTools五态全量归一() {
        // null / 空串 / 空数组 / 仅空白项（[""] 陷阱：JS "".split(',') 产物的 Java 对应态）均=全量（null）
        assertEquals(null, FarmAppComponentAgentImpl.parseEnabledTools(null));
        assertEquals(null, FarmAppComponentAgentImpl.parseEnabledTools(""));
        assertEquals(null, FarmAppComponentAgentImpl.parseEnabledTools("   "));
        assertEquals(null, FarmAppComponentAgentImpl.parseEnabledTools(List.of()));
        assertEquals(null, FarmAppComponentAgentImpl.parseEnabledTools(List.of("")));
        assertEquals(null, FarmAppComponentAgentImpl.parseEnabledTools(List.of("", "  ")));
        assertEquals(null, FarmAppComponentAgentImpl.parseEnabledTools("[]"));
        assertEquals(null, FarmAppComponentAgentImpl.parseEnabledTools("[\"\"]"));
        // 非空白项=仅勾选项；空白项混在被过滤
        assertEquals(java.util.Set.of("a", "b"),
                FarmAppComponentAgentImpl.parseEnabledTools(List.of("a", "", "b")));
        assertEquals(java.util.Set.of("a"),
                FarmAppComponentAgentImpl.parseEnabledTools("[\"a\"]"));
        assertEquals(java.util.Set.of("a"), FarmAppComponentAgentImpl.parseEnabledTools("a"));
    }

    @Test
    void getParams无Spring降级安全返回() {
        // 硬约束：getParams 廉价、无副作用、无 Spring 可安全返回（引擎预检/单测环境）
        List<org.farm2.aiflow.app.paras.model.JsonParamFieldModel> params = component.getParams();
        org.farm2.aiflow.app.paras.model.JsonParamFieldModel enabledTools = params.stream()
                .filter(p -> "enabled_tools".equals(p.getKey()))
                .findFirst().orElseThrow();
        assertEquals("", enabledTools.getDefaultValue(), "默认值必须为空串（null 会让运行期参数装配 NPE）");
        assertEquals(Boolean.FALSE, enabledTools.getRequired(), "必填会拦死“空=全量”的保存");
        // 无 Spring → Registrar 取不到 → 选项降级为空（不抛异常即为本测试主断言）
        assertTrue(enabledTools.getOptions() == null || enabledTools.getOptions().isEmpty());
    }
}
