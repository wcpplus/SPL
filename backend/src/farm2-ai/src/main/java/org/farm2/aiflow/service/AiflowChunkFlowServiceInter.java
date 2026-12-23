package org.farm2.aiflow.service;

import org.farm2.aiflow.app.model.SkcChunk;
import org.farm2.aiflow.app.model.SkcChunkApp;
import org.farm2.aiflow.domain.AiflowChunkFlow;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 分块策略
 *
 * @author cbtg自动生成  2026-3-8 11:38:09
 */
public interface AiflowChunkFlowServiceInter {

    public AiflowChunkFlow insertAiflowChunkFlowEntity(AiflowChunkFlow aiflowChunkFlow);

    public AiflowChunkFlow editAiflowChunkFlowEntity(AiflowChunkFlow aiflowChunkFlow);

    public void delAiflowChunkFlow(String id);

    public AiflowChunkFlow getAiflowChunkFlowById(String id);

    public List<AiflowChunkFlow> getAiflowChunkFlows(DataQuery query);

    public DataResult searchAiflowChunkFlow(DataQuery query);

    public int getAiflowChunkFlowNum(DataQuery query);

    public int getNum(DataQuery query);

    public void toggleStatus(String id);

    public void saveFlowJson(String key, String val);

    /**
     * 通过内容状态选举策略
     *
     * @param appInfo
     * @return
     */
    public AiflowChunkFlow getFlow(SkcChunkApp appInfo);


    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
