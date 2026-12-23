package org.farm2.aiflow.app.agent;

import com.farm2.llm.client.impl.Farm2LlmDashscopeClientImpl;
import com.farm2.llm.client.impl.Farm2LlmDashscopeMmClientImpl;
import com.farm2.llm.client.impl.Farm2LlmDeepseekClientImpl;
import com.farm2.llm.client.impl.Farm2LlmOllamaClientImpl;
import com.farm2.llm.client.impl.Farm2LlmPlexPtClientImpl;
import dev.langchain4j.community.model.dashscope.QwenStreamingChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.ollama.OllamaStreamingChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import org.apache.commons.lang3.StringUtils;
import org.farm2.llm.domain.LlmClient;

import java.time.Duration;

/**
 * ChatModel 适配器工厂：按自有 {@link LlmClient} 配置构建 LangChain4j 流式模型。
 *
 * <p>M1 全程流式，只返回 {@link StreamingChatModel}；模型凭证继续走 DB，模型管理界面不动，
 * 本类只是一层薄转换。每次调用按配置独立构建实例，不做跨配置缓存。
 *
 * <p>设计见 docs/4-阶段档案/archive/第一期/详细设计/智能体Agent/M1-Agent节点方案设计.md 第四节：
 * <ul>
 *   <li>maxTokens 取 {@code LlmClient.tokensize}，空值默认 4096（三厂商均设）；
 *       readTimeout 90s 单请求保险丝仅 OpenAI/Ollama 生效（Qwen builder 无 timeout 方法，javap 核实）；
 *       与组件 timeout_seconds 整节点预算是两个维度。</li>
 *   <li>代理（proxyip/proxyport）M1 不支持（拍板项 5）。</li>
 *   <li>Dashscope 多模态实现类（MM）同样走 Qwen 对话模型——LangChain4j 侧不区分多模态，
 *       且开发库中在用的 Qwen 客户端即 MM 实现。</li>
 * </ul>
 */
public final class AgentChatModelFactory {

    /** tokensize 未配置时的默认 maxTokens */
    private static final int DEFAULT_MAX_TOKENS = 4096;
    /** 单请求 readTimeout 保险丝 */
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(90);
    /** DeepSeek 缺省 OpenAI 兼容接入点 */
    private static final String DEEPSEEK_DEFAULT_BASE_URL = "https://api.deepseek.com/v1";
    /** Ollama 缺省接入点 */
    private static final String OLLAMA_DEFAULT_BASE_URL = "http://127.0.0.1:11434";

    private AgentChatModelFactory() {
    }

    public static StreamingChatModel create(LlmClient client) {
        if (client == null || StringUtils.isBlank(client.getImplclass())) {
            throw new IllegalArgumentException("模型客户端配置为空或缺少实现类(implclass)");
        }
        String impl = client.getImplclass().trim();
        int maxTokens = client.getTokensize() != null && client.getTokensize() > 0
                ? client.getTokensize() : DEFAULT_MAX_TOKENS;

        if (impl.equals(Farm2LlmDeepseekClientImpl.class.getName())) {
            return OpenAiStreamingChatModel.builder()
                    .apiKey(requireApiKey(client))
                    .baseUrl(normalizeOpenAiBaseUrl(client.getBaseurl()))
                    .modelName(requireModelKey(client))
                    .maxTokens(maxTokens)
                    .timeout(READ_TIMEOUT)
                    .build();
        }
        if (impl.equals(Farm2LlmPlexPtClientImpl.class.getName())) {
            if (StringUtils.isBlank(client.getBaseurl())) {
                // 空白会静默落到 OpenAiStreamingChatModel 默认的 api.openai.com，排障方向被带偏
                throw new IllegalArgumentException(
                        "模型客户端[" + client.getName() + "]未配置 baseurl（PlexPt 型须填 OpenAI 兼容转发地址）");
            }
            return OpenAiStreamingChatModel.builder()
                    .apiKey(requireApiKey(client))
                    // PlexPt 通道 baseurl 约定不含 /v1（测试按钮走的 plexpt SDK 会自拼 v1/chat/completions，
                    // DB 存了 /v1 就变 v1v1 404——实踩）；LangChain4j 只拼 /chat/completions，归一补齐
                    .baseUrl(normalizeOpenAiBaseUrl(client.getBaseurl()))
                    .modelName(requireModelKey(client))
                    .maxTokens(maxTokens)
                    .timeout(READ_TIMEOUT)
                    .build();
        }
        if (impl.equals(Farm2LlmDashscopeClientImpl.class.getName())
                || impl.equals(Farm2LlmDashscopeMmClientImpl.class.getName())) {
            return QwenStreamingChatModel.builder()
                    .apiKey(requireApiKey(client))
                    .modelName(requireModelKey(client))
                    // builder 无 timeout 方法（javap 核实）：readTimeout 保险丝仅 OpenAI/Ollama 生效
                    .maxTokens(maxTokens)
                    .build();
        }
        if (impl.equals(Farm2LlmOllamaClientImpl.class.getName())) {
            return OllamaStreamingChatModel.builder()
                    .baseUrl(StringUtils.isBlank(client.getBaseurl())
                            ? OLLAMA_DEFAULT_BASE_URL : stripTrailingSlash(client.getBaseurl()))
                    .modelName(requireModelKey(client))
                    .timeout(READ_TIMEOUT)
                    .build();
        }
        throw new IllegalArgumentException(
                "该模型实现类不支持 Agent 工具调用：" + impl
                        + "（Agent 节点仅支持 DeepSeek/PlexPt/Dashscope/Ollama 对话型客户端）");
    }

    private static String requireApiKey(LlmClient client) {
        if (StringUtils.isBlank(client.getApikey())) {
            throw new IllegalArgumentException(
                    "模型客户端[" + client.getName() + "]未配置 apikey，无法用于 Agent 节点");
        }
        return client.getApikey().trim();
    }

    private static String requireModelKey(LlmClient client) {
        if (StringUtils.isBlank(client.getModelkey())) {
            throw new IllegalArgumentException(
                    "模型客户端[" + client.getName() + "]未配置 modelkey，无法用于 Agent 节点");
        }
        return client.getModelkey().trim();
    }

    /**
     * OpenAI 兼容接入点归一化（DeepSeek/PlexPt 共用）：空则取 DeepSeek 缺省；
     * LangChain4j 的 OpenAI 客户端会在 baseUrl 后拼 {@code /chat/completions}，
     * 故兼容根路径必须含 {@code /v1}，缺失时补上。
     */
    private static String normalizeOpenAiBaseUrl(String baseurl) {
        if (StringUtils.isBlank(baseurl)) {
            return DEEPSEEK_DEFAULT_BASE_URL;
        }
        String url = stripTrailingSlash(baseurl);
        if (!url.endsWith("/v1")) {
            url = url + "/v1";
        }
        return url;
    }

    private static String stripTrailingSlash(String url) {
        if (StringUtils.isBlank(url)) {
            return url;
        }
        String u = url.trim();
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        return u;
    }
}
