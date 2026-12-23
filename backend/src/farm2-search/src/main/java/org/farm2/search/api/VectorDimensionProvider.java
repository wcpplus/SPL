package org.farm2.search.api;

/**
 * 向量维度提供者。
 *
 * <p>背景：ES/Lucene 的 dense_vector 字段在建索引时必须固定维度，而 RAG 向量维度由所用嵌入模型决定，
 * 记录在业务表 {@code AIFLOW_CHUNK_INFO.EMBSIZE} 中。检索模块（farm2-search）
 * 不能反向依赖 farm2-ai，因此通过本 SPI 解耦：由 farm2-ai 提供实现（查询 chunk 表取最大维度），
 * 检索引擎初始化时以 ObjectProvider 注入，未提供实现时回退到配置参数默认值。
 *
 * <p>实现须线程安全；维度只在建索引时读取一次，换嵌入模型导致维度变化时需要重建 RAG 索引。
 */
public interface VectorDimensionProvider {

    /**
     * 返回指定逻辑索引（如 {@link SearchEngineManager#INDEX_RAG}）的向量维度。
     *
     * @param index 逻辑索引名
     * @return 正整数维度；若该索引无向量字段或无法确定，由实现约定返回值（调用方对 rag 必须返回有效值）
     */
    int getVectorDimension(String index);
}
