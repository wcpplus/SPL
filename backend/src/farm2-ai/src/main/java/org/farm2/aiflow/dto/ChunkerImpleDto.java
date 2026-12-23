package org.farm2.aiflow.dto;

import lombok.Data;
import org.farm2.aiflow.app.chunker.inter.FarmChunkerInter;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;

import java.util.List;

/**
 * 封装切片器的实现类定义(前台获取系统实现类时的封装)
 */
@Data
public class ChunkerImpleDto {
    private List<JsonParamFieldModel> params;
    private String title;
    private String description;
    private String modelKey;
    /**
     * 实现类
     */
    private String classKey;
    private FarmChunkerInter impl;
    private String chunkerId;

    public ChunkerImpleDto(FarmChunkerInter chunkerImpl) {
        this.params = chunkerImpl.getParams();
        this.title = chunkerImpl.getTitle();
        this.description = chunkerImpl.getDescription();
        this.classKey = chunkerImpl.getClass().getSimpleName();
        this.impl = chunkerImpl;
        this.modelKey = chunkerImpl.getModelKey();
    }
}
