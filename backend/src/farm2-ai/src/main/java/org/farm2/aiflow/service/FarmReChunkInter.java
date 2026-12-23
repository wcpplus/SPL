package org.farm2.aiflow.service;

import org.farm2.aiflow.app.model.SkcChunk;
import org.farm2.aiflow.app.model.SkcChunkApp;
import org.farm2.aiflow.domain.AiflowChunkFlow;
import org.farm2.aiflow.dto.AppChunkDto;
import org.farm2.aiflow.dto.ChunkTestDto;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.aiflow.app.face.FaceType;

import java.util.List;

public interface FarmReChunkInter {

    /**
     * 重建全部知识切片
     *
     * @param processKey
     */
    public void reChunkByKnowAll(FarmProcessKey processKey);

    /**
     * 按知识分类重建知识切片（含子分类下的知识）
     * 与全量重建的差异：采用"先清后切"语义——该分类下不再命中策略的知识，旧分块一并清除
     *
     * @param processKey
     * @param typeid     分类id
     */
    public void reChunkByKnowTypes(FarmProcessKey processKey, String typeid);

    /**
     * 重建全部知识分类切片
     *
     * @param processKey
     */
    public void reChunkByKnowTypeAll(FarmProcessKey processKey);

    public AppChunkDto getAppChunkByType(FaceType type);

    /**
     * 重建全部标签切片
     *
     * @param processKey
     */
    public void reChunkByTagAll(FarmProcessKey processKey);

    public AppChunkDto getAppChunkByTag(String tagId);
}
