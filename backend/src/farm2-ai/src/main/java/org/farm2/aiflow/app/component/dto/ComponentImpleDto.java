package org.farm2.aiflow.app.component.dto;

import lombok.Data;
import org.farm2.aiflow.app.chunker.inter.FarmChunkerInter;
import org.farm2.aiflow.app.component.inter.FarmAppComponentInter;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;

import java.util.List;

/**
 * 封装智能流程组件的实现类定义(前台获取系统实现类时的封装)
 */
@Data
public class ComponentImpleDto {
    private List<JsonParamFieldModel> params;
    private String title;
    private String description;
    private String modelKey;
    /**
     * 实现类
     */
    private FarmAppComponentInter impl;
    private String componentId;
    private String classKey;

    public ComponentImpleDto(FarmAppComponentInter componentImpl) {
        this.params = componentImpl.getParams();
        this.title = componentImpl.getTitle();
        this.description = componentImpl.getDescription();
        this.impl = componentImpl;
        this.modelKey = componentImpl.getModelKey();
        this.classKey = componentImpl.getClass().getSimpleName();
    }
}
