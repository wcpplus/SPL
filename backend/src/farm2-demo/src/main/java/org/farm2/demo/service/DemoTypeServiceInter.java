package org.farm2.demo.service;

import org.farm2.demo.domain.DemoType;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 演示分类（单表维护规范树形样例）
 *
 * @author farm2-demo
 */
public interface DemoTypeServiceInter {

    public DemoType insertDemoTypeEntity(DemoType demoType);

    public DemoType editDemoTypeEntity(DemoType demoType);

    public void delDemoType(String id);

    public DemoType getDemoTypeById(String id);

    public List<DemoType> getDemoTypes(DataQuery query);

    public DataResult searchDemoType(DataQuery query);

    public int getDemoTypeNum(DataQuery query);

    public int getNum(DataQuery query);

    /**
     * [tree：树形结构使用] 移动节点到目标父节点下
     *
     * @param sourceIds 被移动节点id集合
     * @param targetId  目标父节点id（根为 'NONE'）
     */
    public void moveTreeNode(List<String> sourceIds, String targetId);

    /**
     * [tree：树形结构使用] 按传入ids顺序依次重排SORTCODE
     */
    public void autoSort(List<String> ids);

    /**
     * [tree：树形结构使用] 把节点插入父节点下指定位置，所有兄弟SORTCODE从1连续重排
     *
     * @param id       节点id
     * @param parentId 父节点id
     * @param sort     目标位置（从1开始）
     */
    public void doSort(String id, String parentId, Integer sort);
}
