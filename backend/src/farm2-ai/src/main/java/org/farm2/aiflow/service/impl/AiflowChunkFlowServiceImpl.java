package org.farm2.aiflow.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.flow.model.GraphData;
import org.farm2.aiflow.app.flow.model.Node;
import org.farm2.aiflow.app.flow.utils.FlowGraphUtils;
import org.farm2.aiflow.app.flow.utils.FlowJsonUtils;
import org.farm2.aiflow.app.model.SkcAppType;
import org.farm2.aiflow.app.model.SkcChunk;
import org.farm2.aiflow.app.model.SkcChunkApp;
import org.farm2.aiflow.dao.AiflowChunkerDao;
import org.farm2.aiflow.domain.AiflowChunker;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.aiflow.dao.AiflowChunkFlowDao;
import org.farm2.aiflow.domain.AiflowChunkFlow;
import org.farm2.aiflow.service.AiflowChunkFlowServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 分块策略
 *
 * @author cbtg自动生成  2026-3-8 11:38:09
 */
@Service
@Slf4j
public class AiflowChunkFlowServiceImpl implements AiflowChunkFlowServiceInter {
    @Autowired
    private AiflowChunkerDao aiflowChunkerDao;

    @Autowired
    private AiflowChunkFlowDao aiflowChunkFlowDao;

    @Transactional
    @Override
    public AiflowChunkFlow insertAiflowChunkFlowEntity(AiflowChunkFlow aiflowChunkFlow) {
        FarmDbFields.initInsertBean(aiflowChunkFlow, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(aiflowChunkFlow.getType(), "1", aiflowChunkFlow::setType);
        aiflowChunkFlowDao.insert(aiflowChunkFlow);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return aiflowChunkFlow;
    }

    @Transactional
    @Override
    public AiflowChunkFlow editAiflowChunkFlowEntity(AiflowChunkFlow aiflowChunkFlow) {
        AiflowChunkFlow saveAiflowChunkFlow = getAiflowChunkFlowById(aiflowChunkFlow.getId());
        FarmExceptionUtils.throwNullEx(saveAiflowChunkFlow, I18n.msg("分块策略不存在:?", aiflowChunkFlow.getId()));
        saveAiflowChunkFlow.setId(aiflowChunkFlow.getId());
        saveAiflowChunkFlow.setCtime(aiflowChunkFlow.getCtime());
        saveAiflowChunkFlow.setEtime(aiflowChunkFlow.getEtime());
        saveAiflowChunkFlow.setEuserkey(aiflowChunkFlow.getEuserkey());
        saveAiflowChunkFlow.setCuserkey(aiflowChunkFlow.getCuserkey());
        saveAiflowChunkFlow.setState(aiflowChunkFlow.getState());
        saveAiflowChunkFlow.setNote(aiflowChunkFlow.getNote());
        saveAiflowChunkFlow.setName(aiflowChunkFlow.getName());
        saveAiflowChunkFlow.setKeyid(aiflowChunkFlow.getKeyid());
        saveAiflowChunkFlow.setFlowjson(aiflowChunkFlow.getFlowjson());
        saveAiflowChunkFlow.setTypeids(aiflowChunkFlow.getTypeids());
        saveAiflowChunkFlow.setModel(aiflowChunkFlow.getModel());
        saveAiflowChunkFlow.setExname(aiflowChunkFlow.getExname());

        FarmDbFields.initUpdateBean(saveAiflowChunkFlow, FarmUserContextLoader.getCurrentUser());
        aiflowChunkFlowDao.update(saveAiflowChunkFlow);
        return saveAiflowChunkFlow;
    }

    @Transactional
    @Override
    public AiflowChunkFlow getAiflowChunkFlowById(String id) {
        return aiflowChunkFlowDao.findById(id);
    }

    @Override
    public List<AiflowChunkFlow> getAiflowChunkFlows(DataQuery query) {
        return aiflowChunkFlowDao.queryData(query.setCount(false)).getData(AiflowChunkFlow.class);
    }

    @Transactional
    @Override
    public DataResult searchAiflowChunkFlow(DataQuery query) {
        DataResult result = aiflowChunkFlowDao.queryData(query);
        return result;
    }

    @Override
    public int getAiflowChunkFlowNum(DataQuery query) {
        return aiflowChunkFlowDao.countData(query);
    }

    @Override
    public void toggleStatus(String id) {
        AiflowChunkFlow aiflow = aiflowChunkFlowDao.findById(id);
        aiflow.setState(aiflow.getState().equals("1") ? "0" : "1");
        aiflowChunkFlowDao.update(aiflow);
    }

    /**
     * 保存流程图 JSON 并回写各节点切片器的绑定状态（主表 + 切片器表多表写入，必须同事务：
     * 任一节点校验失败时整体回滚，避免流程 JSON 与切片器绑定状态不一致）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveFlowJson(String id, String flowJson) {
        AiflowChunkFlow flow = aiflowChunkFlowDao.findById(id);
        flow.setFlowjson(flowJson);
        aiflowChunkFlowDao.update(flow);
        GraphData graphData = FlowJsonUtils.getGraphData(flowJson);
        graphData.getNodes().forEach(node -> {
            String appId = node.getData().getAppId();
            String type = node.getData().getType();
            if (StringUtils.isNotBlank(type)) {
                if (StringUtils.isBlank(appId)) {
                    throw new RuntimeException(node.getData().getTitle() + "节点未设置参数");
                }
                AiflowChunker chunker = aiflowChunkerDao.findById(appId);
                if (chunker == null) {
                    throw new RuntimeException(node.getData().getTitle() + "节点实例异常，请重新创建");
                }
                chunker.setState("1");
                chunker.setFlowid(id);
                aiflowChunkerDao.update(chunker);
            }
        });
    }

    @Override
    public AiflowChunkFlow getFlow(SkcChunkApp appInfo) {
        //先查询全部的可用流程
        List<AiflowChunkFlow> flows = aiflowChunkFlowDao.find(DBRuleList.getInstance().add(new DBRule("STATE", "1", "=")).toList());
        List<AiflowChunkFlow> ableflows = new ArrayList<>();
        for (AiflowChunkFlow flow : flows) {
            //校验知识模型：策略指定了具体模型（非空且非SYS_ALL通配）时，知识模型不一致则跳过
            String flowModel = flow.getModel();
            if (StringUtils.isNotBlank(flowModel) && !"SYS_ALL".equals(flowModel)) {
                if ("FILE".equals(flowModel)) {
                    //附件是特殊模型：分块任务里没有独立的附件模型，附件任务归属知识等模型、用fileid标识（非NONE即附件）
                    if (StringUtils.isBlank(appInfo.getFileid()) || "NONE".equals(appInfo.getFileid())) {
                        continue;
                    }
                } else if (!appInfo.getAppmodel().equals(flowModel)) {
                    //做了类型限制，如果知识不是这个模型就跳出
                    continue;
                }
            }
            //校验知识分类
            if (StringUtils.isNotBlank(flow.getTypeids())) {
                boolean containType = false;
                for (SkcAppType type : appInfo.getTypes()) {
                    if (flow.getTypeids().contains(type.getId())) {
                        containType = true;
                    }
                }
                if (!containType) {
                    continue;
                }
            }
            //校验附件扩展名：任务无扩展名（如知识正文）时直接视为不命中，避免 contains(null) 空指针
            if (StringUtils.isNotBlank(flow.getExname())) {
                if (StringUtils.isBlank(appInfo.getFileExName()) || !flow.getExname().contains(appInfo.getFileExName())) {
                    continue;
                }
            }
            ableflows.add(flow);
        }
        if (!ableflows.isEmpty()) {
            //对ableflows排序，限制越多越靠前
            // 逻辑：统计每个流程设置了多少个具体的限制条件（非空且非通配），数量多的排前面
            ableflows.sort((f1, f2) -> {
                int score1 = 0;
                int score2 = 0;
                // 计算 f1 的限制分数
                if (StringUtils.isNotBlank(f1.getModel()) && !"SYS_ALL".equals(f1.getModel())) score1++;
                if (StringUtils.isNotBlank(f1.getTypeids())) score1++;
                if (StringUtils.isNotBlank(f1.getExname())) score1++;
                // 计算 f2 的限制分数
                if (StringUtils.isNotBlank(f2.getModel()) && !"SYS_ALL".equals(f2.getModel())) score2++;
                if (StringUtils.isNotBlank(f2.getTypeids())) score2++;
                if (StringUtils.isNotBlank(f2.getExname())) score2++;
                // 降序排列 (分数高的在前)
                return Integer.compare(score2, score1);
            });
            return ableflows.get(0);
        } else {
            return null;
        }
    }

    @Transactional
    @Override
    public void delAiflowChunkFlow(String id) {
        AiflowChunkFlow flow = aiflowChunkFlowDao.findById(id);
        aiflowChunkerDao.delete(DBRuleList.getInstance().add(new DBRule("FLOWID", id, "=")).toList());
        aiflowChunkFlowDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return aiflowChunkFlowDao.countData(query);
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            AiflowChunkFlow node = getAiflowChunkFlowById(sourceId);
            if (!"NONE".equals(targetId)) {
                AiflowChunkFlow target = getAiflowChunkFlowById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            aiflowChunkFlowDao.update(node);
            // 构造所有树TREECODE
            List<AiflowChunkFlow> list = aiflowChunkFlowDao.findSubNodes(sourceId);
            for (AiflowChunkFlow treenode : list) {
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
            AiflowChunkFlow node =  aiflowChunkFlowDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            aiflowChunkFlowDao.update(node);
        }
    }*/
}
