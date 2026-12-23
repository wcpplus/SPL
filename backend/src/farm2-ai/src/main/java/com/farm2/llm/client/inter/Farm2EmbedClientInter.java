package com.farm2.llm.client.inter;

import org.farm2.llm.domain.LlmClient;

/**
 * 模型向量生成接口
 */
public interface Farm2EmbedClientInter extends Farm2ClientInter {
    public String getName();

    public void init(LlmClient client);

    public float[] getEmbedding(String text);
}
