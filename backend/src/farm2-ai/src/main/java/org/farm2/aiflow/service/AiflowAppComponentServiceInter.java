package org.farm2.aiflow.service;

import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.domain.AiflowAppComponent;
import org.farm2.aiflow.domain.AiflowChunker;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 智能组件
 *
 * @author cbtg自动生成  2026-3-9 12:11:46
 */
public interface AiflowAppComponentServiceInter {

    public AiflowAppComponent insertAiflowAppComponentEntity(AiflowAppComponent aiflowAppComponent);

    public AiflowAppComponent editAiflowAppComponentEntity(AiflowAppComponent aiflowAppComponent);

    public void delAiflowAppComponent(String id);

    public AiflowAppComponent getAiflowAppComponentById(String id);

    public List<AiflowAppComponent> getAiflowAppComponents(DataQuery query);

    public DataResult searchAiflowAppComponent(DataQuery query);

    public int getAiflowAppComponentNum(DataQuery query);

    public int getNum(DataQuery query);

    public List<JsonParamFieldModel> getParams(String chunkerId);

    public void saveJson(String chunkerId, String json);

    public AiflowAppComponent createComponent(String modelType, String json);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
