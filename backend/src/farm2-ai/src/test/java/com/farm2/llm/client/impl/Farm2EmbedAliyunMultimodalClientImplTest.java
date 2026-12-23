package com.farm2.llm.client.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 阿里云向量专用实现的响应解析：DashScope 原生多模态结构优先，兼容 OpenAI 结构；
 * 两种结构都缺失时显式报错，不静默返回空向量（空向量会污染 RAG 索引且难以排查）。
 */
class Farm2EmbedAliyunMultimodalClientImplTest {

    @Test
    void parsesDashscopeNativeMultimodalResponse() {
        String json = """
                {"output":{"embeddings":[{"index":0,"type":"text","embedding":[0.1,0.2,0.3]}]},
                 "usage":{"input_tokens":3},"request_id":"req-1"}
                """;
        float[] vector = Farm2EmbedAliyunMultimodalClientImpl.parseEmbeddings(json);
        assertArrayEquals(new float[]{0.1f, 0.2f, 0.3f}, vector, 0.0001f);
    }

    @Test
    void parsesOpenAiCompatibleResponseWhenBaseUrlOverridden() {
        //运维把 baseurl 配回 OpenAI 兼容端点（换 text-embedding 系列）时也能解析，不必换实现类
        String json = """
                {"object":"list","data":[{"object":"embedding","index":0,"embedding":[1.5,2.5]}],
                 "model":"text-embedding-v4","usage":{"total_tokens":2}}
                """;
        float[] vector = Farm2EmbedAliyunMultimodalClientImpl.parseEmbeddings(json);
        assertArrayEquals(new float[]{1.5f, 2.5f}, vector, 0.0001f);
    }

    @Test
    void rejectsErrorPayloadInsteadOfReturningEmptyVector() {
        //阿里云 404 model_not_supported 之类错误体：必须抛出带响应内容的异常，便于定位模型/端点不匹配
        String json = """
                {"error":{"message":"Unsupported model qwen3-vl-embedding for OpenAI compatibility mode.",
                 "type":"invalid_request_error","code":"model_not_supported"},"request_id":"r-2"}
                """;
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> Farm2EmbedAliyunMultimodalClientImpl.parseEmbeddings(json));
        assertTrue(ex.getMessage().contains("model_not_supported") || ex.getMessage().contains("embeddings"));
    }

    @Test
    void rejectsEmptyEmbeddingsArray() {
        String json = "{\"output\":{\"embeddings\":[]}}";
        assertThrows(RuntimeException.class,
                () -> Farm2EmbedAliyunMultimodalClientImpl.parseEmbeddings(json));
    }

    @Test
    void rejectsMalformedJson() {
        assertThrows(RuntimeException.class,
                () -> Farm2EmbedAliyunMultimodalClientImpl.parseEmbeddings("<html>gateway error</html>"));
    }
}
