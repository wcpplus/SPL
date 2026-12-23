package org.farm2.aiflow.app.chunker.inter;

import org.farm2.aiflow.app.model.SkcChunk;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.base.process.FarmProcessKey;

import java.util.List;
import java.util.Map;

/**
 * 知识切片器接口
 * 通过实现类来实现知识切片
 * 实现类需要在public List<ChunkerImpleDto> getChunkerImpls() 中注册
 */
public interface FarmChunkerInter {

    /**
     * 获得切片器名称标题
     *
     * @return
     */
    public String getTitle();

    /**
     * 切片器模型
     * type: 'TYPE-SEARCH-CHUNK',
     *
     * @return
     */
    public String getModelKey();

    /**
     * 获得切片器描述
     *
     * @return
     */
    public String getDescription();


    /**
     * 获得切片器参数规格
     *
     * @return
     */
    public List<JsonParamFieldModel> getParams();

    /**
     * 执行分片
     *
     * @param text
     * @return
     */
    public List<SkcChunk> run(String text, Map<String, Object> params, List<SkcChunk> SkcChunks, FarmProcessKey processkey);
}
