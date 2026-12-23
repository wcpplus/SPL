package org.farm2.aiflow.service.impl;

import org.farm2.aiflow.dao.AiflowChunkInfoDao;
import org.farm2.search.api.SearchEngineManager;
import org.farm2.search.api.VectorDimensionProvider;
import org.springframework.stereotype.Component;

/**
 * 向量维度 SPI 的 ai-flow 实现：从切片表读取实际使用的最大嵌入维度。
 *
 * <p>背景：ES dense_vector 建索引时必须固定 dims，而维度由嵌入模型决定、记录在
 * {@code AIFLOW_CHUNK_INFO.EMBSIZE}。检索模块（farm2-search）不能反向依赖 ai-flow，
 * 故由本类实现 api 模块的 {@link VectorDimensionProvider}，ES 初始化时经
 * {@code ObjectProvider} 注入调用。取 MAX 是为了兼容历史数据中可能存在的不同维度记录
 * （实际生产中同一部署模型固定，维度一致）。
 *
 * <p>当前只有 RAG 索引有向量字段；其它逻辑索引返回 0（调用方仅对 rag 使用本值）。
 */
@Component
public class ChunkVectorDimensionProvider implements VectorDimensionProvider {

    private final AiflowChunkInfoDao chunkInfoDao;

    public ChunkVectorDimensionProvider(AiflowChunkInfoDao chunkInfoDao) {
        this.chunkInfoDao = chunkInfoDao;
    }

    @Override
    public int getVectorDimension(String index) {
        if (SearchEngineManager.INDEX_RAG.equals(index)) {
            return chunkInfoDao.maxEmbsize();
        }
        return 0;
    }
}
