package com.farm2.llm.client.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.utils.LlmClientImplUtils;
import org.farm2.tools.json.FarmJsons;
import com.farm2.llm.client.inter.Farm2EmbedClientInter;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Farm2EmbedOllamaClientImpl implements Farm2EmbedClientInter {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(Farm2EmbedOllamaClientImpl.class);

    /** 共享 HttpClient（JDK HttpClient 线程安全且内置连接池，禁止每次调用新建） */
    private static final HttpClient SHARED_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private LlmClient paras;

    static {
        // 注册大模型客户端
        LlmClientImplUtils.registImpl(LlmFuncKeyEnum.EMB, "ollama向量", "ollama 接口规范实现", Farm2EmbedOllamaClientImpl.class);
    }

    @Override
    public String getName() {
        return "Ollama_Embedding_SDK";
    }

    @Override
    public Map<String, ParamConf> getNeedParams() {
        return Map.of(
                "baseurl", ParamConf.of("http://127.0.0.1:11434/api/embeddings", true),
                "apikey", ParamConf.optional(),
                "modelkey", ParamConf.required(),
                "tokensize", ParamConf.required()
        );
    }

    @Override
    public void init(LlmClient client) {
        paras = client;
    }

    @Override
    public float[] getEmbedding(String text) {
        // 简单的长度截断逻辑（可选，Ollama 服务端通常会自动处理超过上下文长度的情况，或者报错）
        if (paras.getTokensize() != null && text.length() > paras.getTokensize()) {
            text = text.substring(0, paras.getTokensize() - 1);
        }

        HttpClient httpClient = SHARED_CLIENT;
        Map<String, Object> requestBody = new HashMap<>();

        // Ollama /api/embeddings 标准参数
        requestBody.put("model", paras.getModelkey());
        requestBody.put("prompt", text); // 【修正点 2】单条文本通常用 "prompt" 字段，部分新版也支持 "input"

        // 如果需要指定维度 (仅当模型支持 Matryoshka 时有效)
        // if (paras.getDimensions() != null) {
        //     requestBody.put("dimensions", paras.getDimensions());
        // }

        try {
            String requestBodyString = FarmJsons.toJson(requestBody);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(paras.getBaseurl())) // 这里现在指向 /api/embeddings
                    .header("Content-Type", "application/json")
                    // 如果不需要鉴权，可以去掉 Authorization header，Ollama 默认本地无需 token
                    // .header("Authorization", "Bearer " + paras.getApikey())
                    .timeout(Duration.ofSeconds(10))
                    .POST(HttpRequest.BodyPublishers.ofString(requestBodyString))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 200) {
                return getEmbeddings(response.body());
            } else {
                // 打印详细错误以便调试
                log.error("Ollama 返回错误: {}, 响应内容: {}", response.statusCode(), response.body());
                throw new RuntimeException("Failed to retrieve response, status code: " + response.statusCode() + ", response: " + response.body());
            }
        } catch (Exception e) {
            log.error("调用Ollama向量接口失败", e);
            throw new RuntimeException("发生错误：" + (StringUtils.isBlank(e.getMessage()) ? e.toString() : e.getMessage()) + ", 提示词信息:" + (text.length() > 30 ? text.substring(0, 25) : text) + "...:" + text.length());
        }
    }

    public static float[] getEmbeddings(String json) {
        ObjectMapper objectMapper = new ObjectMapper();
        try {
            Map<String, Object> responseMap = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });

            // Ollama /api/embeddings 的返回结构通常是: { "embedding": [0.1, 0.2...] }
            // 注意：这里是单数 "embedding"，不是 "embeddings" 列表，除非你发送了批量输入
            // 如果是批量输入，返回可能是 { "embeddings": [[...], [...]] }

            Object embObj = responseMap.get("embedding");
            if (embObj == null) {
                // 尝试兼容批量返回的情况
                embObj = responseMap.get("embeddings");
                if (embObj instanceof List) {
                    List<?> list = (List<?>) embObj;
                    if (!list.isEmpty() && list.get(0) instanceof List) {
                        embObj = ((List<List<?>>) list).get(0);
                    }
                }
            }

            if (embObj instanceof List) {
                List<?> embeddingListRaw = (List<?>) embObj;
                float[] embeddingArray = new float[embeddingListRaw.size()];

                // 关键修改点：遍历原始列表，安全地处理每个元素
                for (int i = 0; i < embeddingListRaw.size(); i++) {
                    Object element = embeddingListRaw.get(i);
                    if (element instanceof Number) {
                        // 统一通过 Number 接口获取 float 值，兼容 Integer, Long, Float, Double 等
                        embeddingArray[i] = ((Number) element).floatValue();
                    } else {
                        // 如果遇到非数值类型，抛出异常
                        throw new IllegalArgumentException(
                                "Embedding array contains non-numeric value at index " + i + ": " + element.getClass() + " - " + element
                        );
                    }
                }
                return embeddingArray;
            } else {
                throw new IllegalArgumentException("Unexpected response format from Ollama: 'embedding' field is not a list. Full response: " + json);
            }

        } catch (Exception e) {
            throw new RuntimeException("Error parsing JSON: " + e.getMessage(), e);
        }
    }
}