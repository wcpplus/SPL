package org.farm2.aiflow.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.aiflow.app.chunker.impl.EmbeddingLoadChunker;
import org.farm2.aiflow.app.chunker.impl.OverlapWindowChunker;
import org.farm2.aiflow.app.flow.utils.FlowChunkUtils;
import org.farm2.aiflow.app.model.SkcAppType;
import org.farm2.aiflow.app.model.SkcChunk;
import org.farm2.aiflow.app.model.SkcChunkApp;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.domain.AiflowChunkFlow;
import org.farm2.aiflow.dto.ChunkTestDto;
import org.farm2.aiflow.dto.ChunkerImpleDto;
import org.farm2.aiflow.service.AiflowChunkFlowServiceInter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.aiflow.dao.AiflowChunkerDao;
import org.farm2.aiflow.domain.AiflowChunker;
import org.farm2.aiflow.service.AiflowChunkerServiceInter;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.json.FarmJsons;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 素材切片器
 *
 * @author cbtg自动生成  2026-3-4 17:37:36
 */
@Service
@Slf4j
public class AiflowChunkerServiceImpl implements AiflowChunkerServiceInter {

    @Autowired
    private AiflowChunkerDao aiflowChunkerDao;
    @Autowired
    private AiflowChunkFlowServiceInter aiflowChunkFlowServiceImpl;

    @Transactional
    @Override
    public AiflowChunker insertAiflowChunkerEntity(AiflowChunker aiflowChunker) {
        FarmDbFields.initInsertBean(aiflowChunker, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(aiflowChunker.getType(), "1", aiflowChunker::setType);
        aiflowChunkerDao.insert(aiflowChunker);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return aiflowChunker;
    }

    @Transactional
    @Override
    public AiflowChunker editAiflowChunkerEntity(AiflowChunker aiflowChunker) {
        AiflowChunker saveAiflowChunker = getAiflowChunkerById(aiflowChunker.getId());
        FarmExceptionUtils.throwNullEx(saveAiflowChunker, I18n.msg("素材切片器不存在:?", aiflowChunker.getId()));
        saveAiflowChunker.setId(aiflowChunker.getId());
        saveAiflowChunker.setCtime(aiflowChunker.getCtime());
        saveAiflowChunker.setEtime(aiflowChunker.getEtime());
        saveAiflowChunker.setEuserkey(aiflowChunker.getEuserkey());
        saveAiflowChunker.setCuserkey(aiflowChunker.getCuserkey());
        saveAiflowChunker.setState(aiflowChunker.getState());
        saveAiflowChunker.setNote(aiflowChunker.getNote());
        saveAiflowChunker.setName(aiflowChunker.getName());
        saveAiflowChunker.setClasskey(aiflowChunker.getClasskey());
        saveAiflowChunker.setParas(aiflowChunker.getParas());
        saveAiflowChunker.setSucnum(aiflowChunker.getSucnum());
        saveAiflowChunker.setErrnum(aiflowChunker.getErrnum());
        FarmDbFields.initUpdateBean(saveAiflowChunker, FarmUserContextLoader.getCurrentUser());
        aiflowChunkerDao.update(saveAiflowChunker);
        return saveAiflowChunker;
    }

    @Transactional
    @Override
    public AiflowChunker getAiflowChunkerById(String id) {
        return aiflowChunkerDao.findById(id);
    }

    @Override
    public List<AiflowChunker> getAiflowChunkers(DataQuery query) {
        return aiflowChunkerDao.queryData(query.setCount(false)).getData(AiflowChunker.class);
    }

    @Transactional
    @Override
    public DataResult searchAiflowChunker(DataQuery query) {
        DataResult result = aiflowChunkerDao.queryData(query);
        return result;
    }

    @Override
    public int getAiflowChunkerNum(DataQuery query) {
        return aiflowChunkerDao.countData(query);
    }

    @Transactional
    @Override
    public void delAiflowChunker(String id) {
        /*[tree：树形结构使用]
        if ( aiflowChunkerDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        aiflowChunkerDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return aiflowChunkerDao.countData(query);
    }

    // ... existing code ...
    @Override
    public List<JsonParamFieldModel> getParams(String id) {
        AiflowChunker chunker = aiflowChunkerDao.findById(id);
        if (chunker == null) {
            return List.of();
        }
        List<ChunkerImpleDto> configs = getChunkerImpls();
        ChunkerImpleDto config = configs.stream()
                .filter(node -> node.getClassKey().equals(chunker.getClasskey()))
                .findFirst()
                .orElse(null);
        if (config != null) {
            String json = chunker.getParas();//{"chunk_size":500,"overlap_ratio":20}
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
// ... existing code ...

    @Override
    public List<ChunkerImpleDto> getChunkerImpls() {
        return FlowChunkUtils.getChunkerImpls();
    }

    @Override
    public void toggleStatus(String id) {
        AiflowChunker aiflowChunker = aiflowChunkerDao.findById(id);
        aiflowChunker.setState(aiflowChunker.getState().equals("1") ? "0" : "1");
        aiflowChunkerDao.update(aiflowChunker);
    }

    // 生成切片

    @Override
    public AiflowChunker createAiflowChunker(String modelType, String json) {
        List<ChunkerImpleDto> configs = getChunkerImpls();
        ChunkerImpleDto config = configs.stream()
                .filter(node -> node.getModelKey().equals(modelType))
                .findFirst()
                .orElse(null);
        AiflowChunker chunker = new AiflowChunker();
        if (config == null) {
            throw new RuntimeException("未找到对应的切片器" + modelType);
        }
        chunker.setName(config.getTitle());
        chunker.setClasskey(config.getClassKey());
        chunker.setParas(json);
        chunker.setState("0");
        chunker.setSucnum(0);
        chunker.setErrnum(0);
        chunker = insertAiflowChunkerEntity(chunker);
        return chunker;
    }

    @Override
    public void saveJson(String chunkerId, String json) {
        AiflowChunker chunker = aiflowChunkerDao.findById(chunkerId);
        chunker.setParas(json);
        aiflowChunkerDao.update(chunker);
    }
// ... existing code ...

    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            AiflowChunker node = getAiflowChunkerById(sourceId);
            if (!"NONE".equals(targetId)) {
                AiflowChunker target = getAiflowChunkerById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            aiflowChunkerDao.update(node);
            // 构造所有树TREECODE
            List<AiflowChunker> list = aiflowChunkerDao.findSubNodes(sourceId);
            for (AiflowChunker treenode : list) {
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
            AiflowChunker node =  aiflowChunkerDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            aiflowChunkerDao.update(node);
        }
    }*/
}
