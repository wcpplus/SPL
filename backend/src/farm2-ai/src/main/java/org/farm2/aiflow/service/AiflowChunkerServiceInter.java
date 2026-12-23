package org.farm2.aiflow.service;

import org.farm2.aiflow.app.model.SkcChunk;
import org.farm2.aiflow.app.model.SkcChunkApp;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.domain.AiflowChunker;
import org.farm2.aiflow.dto.ChunkTestDto;
import org.farm2.aiflow.dto.ChunkerImpleDto;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 素材切片器
 *
 * @author cbtg自动生成  2026-3-4 17:37:36
 */
public interface AiflowChunkerServiceInter {

    public AiflowChunker insertAiflowChunkerEntity(AiflowChunker aiflowChunker);

    public AiflowChunker editAiflowChunkerEntity(AiflowChunker aiflowChunker);

    public void delAiflowChunker(String id);

    public AiflowChunker getAiflowChunkerById(String id);

    public List<AiflowChunker> getAiflowChunkers(DataQuery query);

    public DataResult searchAiflowChunker(DataQuery query);

    public int getAiflowChunkerNum(DataQuery query);

    public int getNum(DataQuery query);

    /**
     * 通过id获取实现类自定义参数
     *
     * @param id
     * @return
     */
    public List<JsonParamFieldModel> getParams(String id);

    /**
     * 获得所有分片器实现类
     *
     * @return
     */
    public List<ChunkerImpleDto> getChunkerImpls();

    /**
     * 切换状态，打开或关闭
     *
     * @param id
     */
    public void toggleStatus(String id);


    public AiflowChunker createAiflowChunker(String modelType, String json);

    public void saveJson(String chunkerId, String json);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
