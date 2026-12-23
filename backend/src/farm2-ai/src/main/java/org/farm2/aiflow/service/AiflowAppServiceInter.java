package org.farm2.aiflow.service;

import org.farm2.aiflow.app.component.dto.ComponentImpleDto;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.aiflow.dto.ChunkerImpleDto;
import org.farm2.aiflow.dto.ComponentReferenceDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Map;

import java.util.List;

/**
 * 智能应用
 *
 * @author cbtg自动生成  2026-3-7 11:49:06
 */
public interface AiflowAppServiceInter {

    public AiflowApp insertAiflowAppEntity(AiflowApp aiflowApp);

    public AiflowApp editAiflowAppEntity(AiflowApp aiflowApp);

    public void delAiflowApp(String id);

    public AiflowApp getAiflowAppById(String id);

    public List<AiflowApp> getAiflowApps(DataQuery query);

    public DataResult searchAiflowApp(DataQuery query);

    public int getAiflowAppNum(DataQuery query);

    public int getNum(DataQuery query);

    public void toggleStatus(String id);

    public void saveFlowJson(String id, String flowJson);

    public List<ComponentImpleDto> getAppComponentImpls();

    public AiflowApp getAppByKey(String aiFlowAppKey);
    /**
     * 获得一个可用的智能应用
     *
     * @param keyid
     * @return
     */
    public AiflowApp getAbleAppByKey(String keyid);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);

    void autoSort(List<String> ids);
    */

    /**
     * 扫描所有 aiflowapp 的 flowjson，返回每个 aiflowappcomponent 被哪些流程节点引用
     * 用于"从同类型组件复用"抽屉的节点名列展示（不限于当前流程）。
     * 每次都全量扫描（不缓存），aiflowapp 数量在内部配置场景通常 < 100，性能可接受。
     *
     * @return Map&lt;aiflowappcomponent.id, List&lt;ComponentReferenceDto&gt;&gt;
     */
    java.util.Map<String, java.util.List<org.farm2.aiflow.dto.ComponentReferenceDto>> getComponentNodeReferences();
}
