package org.farm2.aiflow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.aiflow.domain.AiflowChunkInfo;

/**素材切片信息
 * @author cbtg自动生成  2026-3-6 11:56:23
 */
@Mapper
public interface AiflowChunkInfoMapper extends SuperMapper<AiflowChunkInfo> {

    /**
     * 已生成嵌入向量的切片中使用的最大向量维度。
     *
     * <p>供 ES RAG 索引初始化时确定 dense_vector.dims（经
     * {@code ChunkVectorDimensionProvider} → {@code EsIndexInitializer} 调用）。
     * 标准 SQL，兼容人大金仓；无任何切片时返回 null。
     */
    @Select("SELECT MAX(EMBSIZE) FROM AIFLOW_CHUNK_INFO WHERE EMBEDDING IS NOT NULL AND EMBSIZE > 0")
    Integer selectMaxEmbsize();
}