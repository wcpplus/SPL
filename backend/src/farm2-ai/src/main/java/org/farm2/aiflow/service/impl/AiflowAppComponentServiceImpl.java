package org.farm2.aiflow.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.aiflow.app.component.dto.ComponentImpleDto;
import org.farm2.aiflow.app.component.utils.AppComponentUtils;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.aiflow.dao.AiflowAppComponentDao;
import org.farm2.aiflow.domain.AiflowAppComponent;
import org.farm2.aiflow.service.AiflowAppComponentServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.json.FarmJsons;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 智能组件
 *
 * @author cbtg自动生成  2026-3-9 12:11:46
 */
@Service
@Slf4j
public class AiflowAppComponentServiceImpl implements AiflowAppComponentServiceInter {

    @Autowired
    private AiflowAppComponentDao aiflowAppComponentDao;

    @Transactional
    @Override
    public AiflowAppComponent insertAiflowAppComponentEntity(AiflowAppComponent aiflowAppComponent) {
        FarmDbFields.initInsertBean(aiflowAppComponent, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(aiflowAppComponent.getType(), "1", aiflowAppComponent::setType);
        aiflowAppComponentDao.insert(aiflowAppComponent);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return aiflowAppComponent;
    }

    @Transactional
    @Override
    public AiflowAppComponent editAiflowAppComponentEntity(AiflowAppComponent aiflowAppComponent) {
        AiflowAppComponent saveAiflowAppComponent = getAiflowAppComponentById(aiflowAppComponent.getId());
        FarmExceptionUtils.throwNullEx(saveAiflowAppComponent, I18n.msg("智能组件不存在:?", aiflowAppComponent.getId()));
        saveAiflowAppComponent.setId(aiflowAppComponent.getId());
        saveAiflowAppComponent.setCtime(aiflowAppComponent.getCtime());
        saveAiflowAppComponent.setEtime(aiflowAppComponent.getEtime());
        saveAiflowAppComponent.setEuserkey(aiflowAppComponent.getEuserkey());
        saveAiflowAppComponent.setCuserkey(aiflowAppComponent.getCuserkey());
        saveAiflowAppComponent.setState(aiflowAppComponent.getState());
        saveAiflowAppComponent.setNote(aiflowAppComponent.getNote());
        saveAiflowAppComponent.setName(aiflowAppComponent.getName());
        saveAiflowAppComponent.setClasskey(aiflowAppComponent.getClasskey());
        saveAiflowAppComponent.setParas(aiflowAppComponent.getParas());
        saveAiflowAppComponent.setSucnum(aiflowAppComponent.getSucnum());
        saveAiflowAppComponent.setErrnum(aiflowAppComponent.getErrnum());
        saveAiflowAppComponent.setAppid(aiflowAppComponent.getAppid());

        FarmDbFields.initUpdateBean(saveAiflowAppComponent, FarmUserContextLoader.getCurrentUser());
        aiflowAppComponentDao.update(saveAiflowAppComponent);
        return saveAiflowAppComponent;
    }

    @Transactional
    @Override
    public AiflowAppComponent getAiflowAppComponentById(String id) {
        return aiflowAppComponentDao.findById(id);
    }

    @Override
    public List<AiflowAppComponent> getAiflowAppComponents(DataQuery query) {
        return aiflowAppComponentDao.queryData(query.setCount(false)).getData(AiflowAppComponent.class);
    }

    @Transactional
    @Override
    public DataResult searchAiflowAppComponent(DataQuery query) {
        DataResult result = aiflowAppComponentDao.queryData(query);
        return result;
    }

    @Override
    public int getAiflowAppComponentNum(DataQuery query) {
        return aiflowAppComponentDao.countData(query);
    }

    @Transactional
    @Override
    public void delAiflowAppComponent(String id) {
        /*[tree：树形结构使用]
        if ( aiflowAppComponentDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        aiflowAppComponentDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return aiflowAppComponentDao.countData(query);
    }

    @Override
    public List<JsonParamFieldModel> getParams(String comId) {
        AiflowAppComponent com = aiflowAppComponentDao.findById(comId);
        if (com == null) {
            return List.of();
        }
        List<ComponentImpleDto> configs = AppComponentUtils.getComponentImplDtos();
        ComponentImpleDto config = configs.stream()
                .filter(node -> node.getClassKey().equals(com.getClasskey()))
                .findFirst()
                .orElse(null);
        if (config != null) {
            String json = com.getParas();//{"chunk_size":500,"overlap_ratio":20}
            //把jsong中对应key的值赋给params
            config.getParams().forEach(node -> {
                Object value = FarmJsons.getJsonValue(json, node.getKey());
                if (value != null) {
                    node.setDefaultValue(value);
                }
            });
            return config.getParams();
        } else {
            return null;
        }
    }

    @Override
    public void saveJson(String chunkerId, String json) {
        AiflowAppComponent com = aiflowAppComponentDao.findById(chunkerId);
        com.setParas(json);
        aiflowAppComponentDao.update(com);
    }

    @Override
    public AiflowAppComponent createComponent(String modelType, String json) {
        List<ComponentImpleDto> configs = AppComponentUtils.getComponentImplDtos();
        ComponentImpleDto config = configs.stream()
                .filter(node -> node.getModelKey().equals(modelType))
                .findFirst()
                .orElse(null);
        AiflowAppComponent com = new AiflowAppComponent();
        if (config == null) {
            throw new RuntimeException("未找到对应的组件" + modelType);
        }
        com.setName(config.getTitle());
        com.setClasskey(config.getClassKey());
        com.setParas(json);
        com.setState("0");
        com.setSucnum(0);
        com.setErrnum(0);
        com = insertAiflowAppComponentEntity(com);
        return com;
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            AiflowAppComponent node = getAiflowAppComponentById(sourceId);
            if (!"NONE".equals(targetId)) {
                AiflowAppComponent target = getAiflowAppComponentById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            aiflowAppComponentDao.update(node);
            // 构造所有树TREECODE
            List<AiflowAppComponent> list = aiflowAppComponentDao.findSubNodes(sourceId);
            for (AiflowAppComponent treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/

    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            AiflowAppComponent node =  aiflowAppComponentDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            aiflowAppComponentDao.update(node);
        }
    }*/
}
