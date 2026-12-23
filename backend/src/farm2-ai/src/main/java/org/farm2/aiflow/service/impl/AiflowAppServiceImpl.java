package org.farm2.aiflow.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.component.dto.ComponentImpleDto;
import org.farm2.aiflow.app.component.utils.AppComponentUtils;
import org.farm2.aiflow.app.flow.model.GraphData;
import org.farm2.aiflow.app.flow.model.Node;
import org.farm2.aiflow.app.flow.utils.FlowJsonUtils;
import org.farm2.aiflow.dao.AiflowAppComponentDao;
import org.farm2.aiflow.domain.AiflowAppComponent;
import org.farm2.aiflow.dto.ComponentReferenceDto;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.aiflow.dao.AiflowAppDao;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.aiflow.service.AiflowAppServiceInter;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 智能应用
 *
 * @author cbtg自动生成  2026-3-7 11:49:06
 */
@Service
@Slf4j
public class AiflowAppServiceImpl implements AiflowAppServiceInter {

    @Autowired
    private AiflowAppComponentDao aiflowAppComponentDao;
    @Autowired
    private AiflowAppDao aiflowAppDao;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    /** 工作流引用查询（实现在 farm2-service）；缺席时不拦截（独立测试环境） */
    @Autowired(required = false)
    private org.farm2.aiflow.app.face.FlowAppReferenceFace flowAppReferenceFace;

    @Transactional
    @Override
    public AiflowApp insertAiflowAppEntity(AiflowApp aiflowApp) {
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = aiflowApp.getSortcode();
        FarmDbFields.initInsertBean(aiflowApp, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(aiflowApp.getType(), "1", aiflowApp::setType);
        checkKeyid(aiflowApp.getKeyid(), null);
        aiflowAppDao.insert(aiflowApp);
        resourceFileServiceImpl.submit(aiflowApp.getImgid(), Farm2RegisteTypeEnum.AIFLOW_APP, aiflowApp.getId());
        // 插入后按用户指定的sortcode位置重排，避免sort重复；未指定时自动追加末尾
        if (userSortcode != null && userSortcode >= 1) {
            doSort(aiflowApp.getId(), userSortcode);
        } else {
            // 未指定排序位：追加到末尾（doSort 越界自动收敛到末尾，同时把存量乱序/重号一并重排修复）
            doSort(aiflowApp.getId(), aiflowAppDao.findAll().size());
        }
        return aiflowApp;
    }

    /**
     * 检查keyid是不是唯一的，如果不是就报错
     */
    private void checkKeyid(String keyId, String id) {
        if (StringUtils.isBlank(keyId)) {
            throw new FarmAppException("智能应用的 KEYID 不存在");
        }
        // 创建一个查询对象，用于检查 keyid 是否已存在
        DataQuery query = new DataQuery();
        query.addRule(new DBRule("KEYID", keyId.trim(), "="));
        query.addRule(new DBRule("ID", id, "!="), StringUtils.isNotBlank(id));
        // 查询是否存在同名的记录
        long count = aiflowAppDao.countData(query);
        if (count > 0) {
            // 如果存在，则抛出异常
            throw new FarmAppException(I18n.msg("智能应用的 KEYID 已存在: ?", keyId));
        }
    }


    @Transactional
    @Override
    public AiflowApp editAiflowAppEntity(AiflowApp aiflowApp) {
        AiflowApp saveAiflowApp = getAiflowAppById(aiflowApp.getId());
        resourceFileServiceImpl.cancel(saveAiflowApp.getImgid(), Farm2RegisteTypeEnum.AIFLOW_APP, aiflowApp.getId());
        FarmExceptionUtils.throwNullEx(saveAiflowApp, I18n.msg("智能应用不存在:?", aiflowApp.getId()));
        // sortcode 是否变化（决定更新后是否需要重排）
        boolean needResort = !Objects.equals(saveAiflowApp.getSortcode(), aiflowApp.getSortcode());
        saveAiflowApp.setId(aiflowApp.getId());
        saveAiflowApp.setCtime(aiflowApp.getCtime());
        saveAiflowApp.setEtime(aiflowApp.getEtime());
        saveAiflowApp.setEuserkey(aiflowApp.getEuserkey());
        saveAiflowApp.setCuserkey(aiflowApp.getCuserkey());
        saveAiflowApp.setState(aiflowApp.getState());
        saveAiflowApp.setNote(aiflowApp.getNote());
        saveAiflowApp.setName(aiflowApp.getName());
        saveAiflowApp.setKeyid(aiflowApp.getKeyid());
        saveAiflowApp.setSortcode(aiflowApp.getSortcode());
        saveAiflowApp.setImgid(aiflowApp.getImgid());
        checkKeyid(aiflowApp.getKeyid(), saveAiflowApp.getId());
        FarmDbFields.initUpdateBean(saveAiflowApp, FarmUserContextLoader.getCurrentUser());
        aiflowAppDao.update(saveAiflowApp);
        resourceFileServiceImpl.submit(aiflowApp.getImgid(), Farm2RegisteTypeEnum.AIFLOW_APP, aiflowApp.getId());
        // sortcode 变化时按指定位置重排，避免排序重复
        if (needResort && aiflowApp.getSortcode() != null) {
            doSort(aiflowApp.getId(), aiflowApp.getSortcode());
        }
        return saveAiflowApp;
    }

    /**
     * 将指定记录插入到目标排序位（sort 从1开始），其余记录依次让位，全表从1开始重新编号，保证排序号不重号
     */
    private void doSort(String id, Integer sort) {
        List<AiflowApp> nodes = aiflowAppDao.findAll();
        FarmSortUtils.doSort(nodes, id, sort, AiflowApp::getId, AiflowApp::getSortcode,
                AiflowApp::setSortcode, aiflowAppDao::update);
    }

    @Transactional
    @Override
    public AiflowApp getAiflowAppById(String id) {
        return aiflowAppDao.findById(id);
    }

    @Override
    public List<AiflowApp> getAiflowApps(DataQuery query) {
        return aiflowAppDao.queryData(query.setCount(false)).getData(AiflowApp.class);
    }


    @Transactional
    @Override
    public DataResult searchAiflowApp(DataQuery query) {
        DataResult result = aiflowAppDao.queryData(query);
        return result;
    }

    @Override
    public int getAiflowAppNum(DataQuery query) {
        return aiflowAppDao.countData(query);
    }


    @Transactional
    @Override
    public void delAiflowApp(String id) {
        AiflowApp saveAiflowApp = aiflowAppDao.findById(id);
        //悬空删除拦截：被流程 AI 节点引用时拒绝（face 缺席=未接入工作流，跳过）
        if (flowAppReferenceFace != null) {
            List<org.farm2.aiflow.app.face.FlowAppReferenceFace.Reference> references =
                    flowAppReferenceFace.findReferences(saveAiflowApp.getKeyid());
            if (!references.isEmpty()) {
                throw new RuntimeException(buildReferenceMessage(saveAiflowApp, references));
            }
        }
        resourceFileServiceImpl.cancel(saveAiflowApp.getImgid(), Farm2RegisteTypeEnum.AIFLOW_APP, saveAiflowApp.getId());
        aiflowAppComponentDao.delete(DBRuleList.getInstance().add(new DBRule("APPID", id, "=")).toList());
        aiflowAppDao.deleteById(id);
    }

    /** 组装引用拦截消息：应用被哪些流程（版本状态）节点引用 */
    private static String buildReferenceMessage(
            AiflowApp app,
            List<org.farm2.aiflow.app.face.FlowAppReferenceFace.Reference> references) {
        StringBuilder msg = new StringBuilder("智能应用「")
                .append(app.getName()).append("」正被 ")
                .append(references.size()).append(" 个流程节点引用，不能删除：");
        int limit = Math.min(references.size(), 10);
        for (int i = 0; i < limit; i++) {
            org.farm2.aiflow.app.face.FlowAppReferenceFace.Reference r = references.get(i);
            if (i > 0) {
                msg.append("；");
            }
            msg.append(r.getDefineName()).append("（").append(r.getVersionState())
                    .append("）-").append(r.nodeName());
        }
        if (references.size() > limit) {
            msg.append(" 等 ").append(references.size()).append(" 处");
        }
        msg.append("。请先修改这些流程节点（删除/更换应用）后再删除");
        return msg.toString();
    }

    @Override
    public int getNum(DataQuery query) {
        return aiflowAppDao.countData(query);
    }

    @Override
    public void toggleStatus(String id) {
        AiflowApp aiflowapp = aiflowAppDao.findById(id);
        aiflowapp.setState(aiflowapp.getState().equals("1") ? "0" : "1");
        aiflowAppDao.update(aiflowapp);
    }

    /**
     * 保存流程图 JSON 并回写各节点组件的绑定状态（主表 + 组件表多表写入，必须同事务：
     * 任一节点校验失败时整体回滚，避免流程 JSON 与组件绑定状态不一致）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveFlowJson(String id, String flowJson) {
        AiflowApp flow = aiflowAppDao.findById(id);
        flow.setFlowjson(flowJson);
        aiflowAppDao.update(flow);
        GraphData graphData = FlowJsonUtils.getGraphData(flowJson);
        graphData.getNodes().forEach(node -> {
            String appId = node.getData().getAppId();
            String type = node.getData().getType();
            if (StringUtils.isNotBlank(type)) {
                if (StringUtils.isBlank(appId)) {
                    throw new RuntimeException(node.getData().getTitle() + "节点未设置参数");
                }
                AiflowAppComponent com = aiflowAppComponentDao.findById(appId);
                if (com == null) {
                    throw new RuntimeException(node.getData().getTitle() + "节点实例异常，请重新创建");
                }
                com.setState("1");
                com.setAppid(id);
                aiflowAppComponentDao.update(com);
            }
        });
    }

    @Override
    public List<ComponentImpleDto> getAppComponentImpls() {
        return AppComponentUtils.getComponentImplDtos();
    }

    @Override
    public AiflowApp getAppByKey(String aiFlowAppKey) {
        return aiflowAppDao.queryOne(DBRuleList.getInstance().
                add(new DBRule("KEYID", aiFlowAppKey, "=")).toList());
    }

    @Override
    public AiflowApp getAbleAppByKey(String keyid) {
        AiflowApp app = getAppByKey(keyid);
        if (app != null && app.getState().equals("1")) {
            return app;
        }
        return null;
    }

    @Override
    public Map<String, List<ComponentReferenceDto>> getComponentNodeReferences() {
        Map<String, List<ComponentReferenceDto>> result = new HashMap<>();
        // 查所有 aiflowapp（pageSize 调大；不缓存，每次全量扫描）
        // 内部配置场景 aiflowapp 数量通常 < 100，flowjson 一般 < 50KB，总扫描量 < 5MB，单次 < 500ms
        DataQuery query = DataQuery.getInstance();
        query.setPage(1);
        query.setCount(true);
        query.setPageSize(1000);
        DataResult allAppsResult = aiflowAppDao.queryData(query);
        List<Map<String, Object>> allApps = allAppsResult.getData();
        if (allApps == null || allApps.isEmpty()) {
            return result;
        }
        for (Map<String, Object> appMap : allApps) {
            String appId = (String) appMap.get("ID");
            String appName = (String) appMap.get("NAME");
            Object flowjsonObj = appMap.get("FLOWJSON");
            if (!(flowjsonObj instanceof String) || ((String) flowjsonObj).isEmpty()) {
                continue;
            }
            try {
                GraphData graph = FlowJsonUtils.getGraphData((String) flowjsonObj);
                if (graph == null || graph.getNodes() == null) {
                    continue;
                }
                for (Node node : graph.getNodes()) {
                    if (node.getData() == null) {
                        continue;
                    }
                    String compId = node.getData().getAppId();
                    if (StringUtils.isBlank(compId)) {
                        continue;
                    }
                    String title = node.getData().getTitle();
                    if (title == null) {
                        title = "";
                    }
                    ComponentReferenceDto ref = new ComponentReferenceDto();
                    ref.setAppId(appId);
                    ref.setAppName(appName);
                    ref.setNodeId(node.getId());
                    ref.setNodeTitle(title);
                    result.computeIfAbsent(compId, k -> new ArrayList<>()).add(ref);
                }
            } catch (Exception e) {
                // 单个 flowjson 解析失败不影响其他流程
                log.warn("component-references 扫描 flowjson 失败 appId={}", appId, e);
            }
        }
        return result;
    }

}
