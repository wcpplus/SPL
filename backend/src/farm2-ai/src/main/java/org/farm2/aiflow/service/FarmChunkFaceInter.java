package org.farm2.aiflow.service;

import org.farm2.aiflow.app.model.SkcChunk;
import org.farm2.aiflow.app.model.SkcChunkApp;
import org.farm2.aiflow.domain.AiflowChunkFlow;
import org.farm2.aiflow.dto.ChunkTestDto;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.process.FarmProcessKey;

import java.util.List;

public interface FarmChunkFaceInter {


    /**
     * 获得当前等待切片任务数量
     *
     * @return
     */
    public int getQueueSize();

    /**
     * 生成一组业务切片
     *
     * @param text
     * @param app
     */
    public void genateChunk(String text, SkcChunkApp app);

    /**
     * 测试分片策略
     *
     * @param testData
     * @return
     */
    public List<SkcChunk> runTest(ChunkTestDto testData, FarmProcessKey processkey);

    // ... existing code ...
    public List<SkcChunk> runAndGetChunks(String text, SkcChunkApp appInfo, FarmProcessKey processkey);

    /**
     * 执行一个策略
     *
     * @param text    原始文件
     * @param appInfo 知识应用信息
     * @param flow    流程
     * @return
     */
    public List<SkcChunk> runFlow(String text, SkcChunkApp appInfo, AiflowChunkFlow flow);

    /**
     * 批量删除某种模型的所有切片
     *
     * @param f2EObjectT
     */
    public void deleteAll(F2EObjectT f2EObjectT);

    /**
     * 批量删除某个模型下的切片
     *
     * @param appId
     */
    public void deleteChunkByAppId(String appId);

    /**
     * 批量删除某个文件下的切片
     *
     * @param fileid
     */
    public void deleteChunkByFileId(String appId,String fileid);
}
