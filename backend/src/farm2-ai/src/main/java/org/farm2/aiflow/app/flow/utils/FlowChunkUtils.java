package org.farm2.aiflow.app.flow.utils;

import org.farm2.aiflow.app.chunker.impl.EmbeddingLoadChunker;
import org.farm2.aiflow.app.chunker.impl.OverlapWindowChunker;
import org.farm2.aiflow.dto.ChunkerImpleDto;

import java.util.List;

public class FlowChunkUtils {


    /**
     * 获得所有实现类
     *
     * <p>设计决策：原先注册了三个切片器（LLMEnhancedChunker / OverlapWindowChunker / EmbeddingLoadChunker），
     * LLMEnhancedChunker 已于 2026-08-08 彻底删除（双重死代码：调用慢 + 元数据未持久化），
     * 详见 ADR-0015 §"方案 D"。
     *
     * @return
     */
    public static List<ChunkerImpleDto> getChunkerImpls() {
        List<ChunkerImpleDto> configs = List.of(
                new ChunkerImpleDto(new OverlapWindowChunker()),//移动窗口切片
                new ChunkerImpleDto(new EmbeddingLoadChunker())//向量模型嵌入
        );
        return configs;
    }
}
