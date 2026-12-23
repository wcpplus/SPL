package com.farm2.llm.client.impl;

import com.farm2.llm.client.inter.Farm2EmbedClientInter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.utils.LlmClientImplUtils;
import org.farm2.tools.json.FarmJsons;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 阿里云向量专用（DashScope 原生多模态向量接口）。
 *
 * <p>与 {@link Farm2EmbedAliyunClientImpl}（OpenAI 兼容端点 compatible-mode/v1/embeddings）的区别：
 * qwen3-vl-embedding 等多模态向量模型不被 OpenAI 兼容模式接受（服务端报
 * "Unsupported model ... for OpenAI compatibility mode"，HTTP 404 + model_not_supported），
 * 必须走 DashScope 原生接口，且请求/响应结构不同：
 * <pre>
 * 请求  POST {baseurl}
 *       Authorization: Bearer {apikey}
 *       {"model":"qwen3-vl-embedding","input":{"contents":[{"text":"..."}]}}
 * 响应  {"output":{"embeddings":[{"index":0,"embedding":[...]}]},"request_id":"..."}
 * </pre>
 *
 * <p>配置纪律：baseurl 暴露为可配参数，默认千问 MaaS 多模态向量端点（见 DEFAULT_BASEURL 注释）；
 * 模型可用性与端点以阿里云控制台/文档为准，若返回 model_not_supported 先核对模型名与端点，不必改代码。
 * 本接口不支持 OpenAI 兼容模式的 dimensions/encoding_format 参数，故不下发（避免非法参数报错）。
 *
 * <p>解析兼容：优先按 DashScope 原生 output.embeddings 取向量；
 * 若运维把 baseurl 配回 OpenAI 兼容端点（换用 text-embedding 系列），也能解析 data[0].embedding，
 * 两种结构都不会静默返回空向量。
 */
public class Farm2EmbedAliyunMultimodalClientImpl implements Farm2EmbedClientInter {

    /** 共享 HttpClient（JDK HttpClient 线程安全且内置连接池，禁止每次调用新建） */
    private static final HttpClient SHARED_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * DashScope 原生多模态向量默认端点（可在接口配置中覆盖）。
     * 实测来源：官方 Java demo baseUrl = https://cn-beijing.maas.qianwenaiapi.com/api/v1，
     * 经本地回显观察 SDK 实际请求路径为 services/embeddings/multimodal-embedding/multimodal-embedding
     * （单数 multimodal-embedding，复数 multimodal-embeddings 会被服务端判 url error）。
     * qwen3-vl-embedding 在旧域名 dashscope.aliyuncs.com 与 OpenAI 兼容端点均不可用，必须用千问 MaaS 域名。
     */
    public static final String DEFAULT_BASEURL =
            "https://cn-beijing.maas.qianwenaiapi.com/api/v1/services/embeddings/multimodal-embedding/multimodal-embedding";

    private LlmClient paras;

    static {
        //注册大模型客户端（另需在 LlmClientRegistrar 登记以触发本 static 块）
        LlmClientImplUtils.registImpl(LlmFuncKeyEnum.EMB, "阿里云向量专用",
                "DashScope 原生多模态向量接口（qwen3-vl-embedding 等不支持 OpenAI 兼容模式的模型）",
                Farm2EmbedAliyunMultimodalClientImpl.class);
    }

    @Override
    public String getName() {
        return "Aliyun_Multimodal_Embedding_SDK";
    }

    @Override
    public Map<String, ParamConf> getNeedParams() {
        return Map.of(
                "baseurl", ParamConf.of(DEFAULT_BASEURL, true),
                "apikey", ParamConf.required(),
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
        if (paras.getTokensize() != null && text.length() > paras.getTokensize()) {
            text = text.substring(0, paras.getTokensize() - 1);
        }
        //DashScope 多模态向量请求体：input.contents 为内容数组，本系统嵌入调用方只传纯文本
        Map<String, Object> requestBody = Map.of(
                "model", paras.getModelkey(),
                "input", Map.of("contents", List.of(Map.of("text", text))));
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(paras.getBaseurl()))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + paras.getApikey())
                    .POST(HttpRequest.BodyPublishers.ofString(FarmJsons.toJson(requestBody)))
                    .build();
            HttpResponse<String> response = SHARED_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new RuntimeException("Failed to retrieve response, status code: "
                        + response.statusCode() + ", response: " + response.body());
            }
            return parseEmbeddings(response.body());
        } catch (Exception e) {
            throw new RuntimeException(e + ",提示词信息:"
                    + (text.length() > 30 ? text.substring(0, 25) : text) + "...:" + text.length());
        }
    }

    /**
     * 解析向量：DashScope 原生 output.embeddings[0].embedding 优先，
     * 兼容 OpenAI 结构 data[0].embedding；两种结构都没有时显式报错（不静默返空向量）。
     */
    public static float[] parseEmbeddings(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode array = null;
            if (root.hasNonNull("output") && root.get("output").has("embeddings")) {
                array = root.get("output").get("embeddings");
            } else if (root.has("data")) {
                array = root.get("data");
            }
            if (array == null || !array.isArray() || array.isEmpty()) {
                throw new RuntimeException("向量响应中未找到 embeddings/data 数组: " + abbreviate(json));
            }
            JsonNode vector = array.get(0).get("embedding");
            if (vector == null || !vector.isArray() || vector.isEmpty()) {
                throw new RuntimeException("向量响应首条缺少 embedding 数组: " + abbreviate(json));
            }
            float[] result = new float[vector.size()];
            for (int i = 0; i < vector.size(); i++) {
                result[i] = (float) vector.get(i).asDouble();
            }
            return result;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("向量响应解析失败: " + e.getMessage(), e);
        }
    }

    private static String abbreviate(String json) {
        if (json == null) {
            return "null";
        }
        return json.length() > 300 ? json.substring(0, 300) + "..." : json;
    }
}
