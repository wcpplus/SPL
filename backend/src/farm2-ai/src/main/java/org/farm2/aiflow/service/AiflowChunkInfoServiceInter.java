package org.farm2.aiflow.service;

import org.farm2.aiflow.app.model.SkcChunkApp;
import org.farm2.aiflow.domain.AiflowChunkInfo;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 素材切片信息
 *
 * @author cbtg自动生成  2026-3-6 11:56:23
 */
public interface AiflowChunkInfoServiceInter {

    public AiflowChunkInfo insertAiflowChunkInfoEntity(AiflowChunkInfo aiflowChunkInfo);

    public AiflowChunkInfo editAiflowChunkInfoEntity(AiflowChunkInfo aiflowChunkInfo);

    public void delAiflowChunkInfo(String id);

    public AiflowChunkInfo getAiflowChunkInfoById(String id);

    public List<AiflowChunkInfo> getAiflowChunkInfos(DataQuery query);

    public DataResult searchAiflowChunkInfo(DataQuery query);

    public int getAiflowChunkInfoNum(DataQuery query);

    public int getNum(DataQuery query);

    public void deletes(String appid, String fileid);
    public void deletes(String appid);
    public void deleteAllByModel(F2EObjectT f2EObjectT);

    /**
     * 为指定切片重新生成向量并写回数据库与 RAG 索引（每次都重新嵌入、覆盖已有向量）。
     * <p>处理过程通过 {@link FarmProcessKey} 上报进度：进度按切片计数，结束时汇总成功/失败数。
     * 内容为空或长度 &le;2 的切片跳过；向量维度 &gt;1024 视为不可用，不写库，仅在 EMBMODEL 标记警告。
     *
     * @param ids          要嵌入的切片 ID 列表
     * @param llmClientId  向量模型客户端 ID（EMB 类型）
     * @param processKey   进度上报 key
     */
    void embedChunks(List<String> ids, String llmClientId, FarmProcessKey processKey);
}
