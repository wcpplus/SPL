package org.farm2.aiflow.app.agent;

import com.farm2.llm.client.impl.Farm2LlmDashscopeClientImpl;
import com.farm2.llm.client.impl.Farm2LlmDashscopeMmClientImpl;
import com.farm2.llm.client.impl.Farm2LlmDeepseekClientImpl;
import com.farm2.llm.client.impl.Farm2LlmDemoClientImpl;
import com.farm2.llm.client.impl.Farm2LlmOllamaClientImpl;
import com.farm2.llm.client.impl.Farm2LlmPlexPtClientImpl;
import dev.langchain4j.community.model.dashscope.QwenStreamingChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.ollama.OllamaStreamingChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import org.farm2.llm.domain.LlmClient;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link AgentChatModelFactory} 单测：只验证"按配置建出正确模型实例/明确拒绝"，
 * 构建过程不发网络请求。
 */
class AgentChatModelFactoryTest {

    private LlmClient client(String implclass) {
        LlmClient c = new LlmClient();
        c.setName("test-" + implclass);
        c.setImplclass(implclass);
        c.setApikey("sk-fake-for-build-only");
        c.setModelkey("fake-model");
        c.setBaseurl("http://127.0.0.1:9/");
        return c;
    }

    @Test
    void deepseek映射为OpenAI流式模型() {
        StreamingChatModel model = AgentChatModelFactory.create(
                client(Farm2LlmDeepseekClientImpl.class.getName()));
        assertInstanceOf(OpenAiStreamingChatModel.class, model);
    }

    @Test
    void plexPt映射为OpenAI流式模型() {
        StreamingChatModel model = AgentChatModelFactory.create(
                client(Farm2LlmPlexPtClientImpl.class.getName()));
        assertInstanceOf(OpenAiStreamingChatModel.class, model);
    }

    @Test
    void dashscope映射为Qwen流式模型() {
        StreamingChatModel model = AgentChatModelFactory.create(
                client(Farm2LlmDashscopeClientImpl.class.getName()));
        assertInstanceOf(QwenStreamingChatModel.class, model);
    }

    @Test
    void dashscope多模态实现同样映射为Qwen流式模型() {
        StreamingChatModel model = AgentChatModelFactory.create(
                client(Farm2LlmDashscopeMmClientImpl.class.getName()));
        assertInstanceOf(QwenStreamingChatModel.class, model);
    }

    @Test
    void ollama映射为Ollama流式模型() {
        StreamingChatModel model = AgentChatModelFactory.create(
                client(Farm2LlmOllamaClientImpl.class.getName()));
        assertInstanceOf(OllamaStreamingChatModel.class, model);
    }

    @Test
    void 不支持的实现类明确报错() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> AgentChatModelFactory.create(client(Farm2LlmDemoClientImpl.class.getName())));
        assertTrue(e.getMessage().contains("不支持 Agent 工具调用"));
    }

    @Test
    void 缺apikey明确报错() {
        LlmClient c = client(Farm2LlmDeepseekClientImpl.class.getName());
        c.setApikey("");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> AgentChatModelFactory.create(c));
        assertTrue(e.getMessage().contains("apikey"));
    }

    @Test
    void 缺modelkey明确报错() {
        LlmClient c = client(Farm2LlmDashscopeClientImpl.class.getName());
        c.setModelkey(" ");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> AgentChatModelFactory.create(c));
        assertTrue(e.getMessage().contains("modelkey"));
    }

    @Test
    void 空配置明确报错() {
        assertThrows(IllegalArgumentException.class, () -> AgentChatModelFactory.create(null));
        assertThrows(IllegalArgumentException.class,
                () -> AgentChatModelFactory.create(client(" ")));
    }

    @Test
    void 错误分类器命中工具不支持类错误() {
        assertTrue(AgentModelErrorClassifier.isToolsNotSupported(
                new RuntimeException("status code 400: tools is not supported in this model")));
        assertTrue(AgentModelErrorClassifier.isToolsNotSupported(
                new RuntimeException("wrap",
                        new IllegalStateException("this model does not support function calling"))));
    }

    @Test
    void 错误分类器不误伤普通错误() {
        // 无工具语义词：不命中
        assertTrue(!AgentModelErrorClassifier.isToolsNotSupported(
                new RuntimeException("status code 401: invalid api key")));
        // 无否定语义词（模型乱填参数导致的 400）：不命中
        assertTrue(!AgentModelErrorClassifier.isToolsNotSupported(
                new RuntimeException("tool hr_active_headcount execution finished")));
        // 裸 invalid + 工具语义词 = 参数/schema 错误，不得误判为"模型不支持工具"
        assertTrue(!AgentModelErrorClassifier.isToolsNotSupported(
                new RuntimeException("Invalid function_call arguments")));
        assertTrue(!AgentModelErrorClassifier.isToolsNotSupported(
                new RuntimeException("Invalid parameter: tools[0].function.parameters")));
        assertTrue(!AgentModelErrorClassifier.isToolsNotSupported(new RuntimeException()));
    }

    @Test
    void plexPt空baseurl明确报错() {
        LlmClient c = client(Farm2LlmPlexPtClientImpl.class.getName());
        c.setBaseurl(" ");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> AgentChatModelFactory.create(c));
        assertTrue(e.getMessage().contains("baseurl"));
    }
}
