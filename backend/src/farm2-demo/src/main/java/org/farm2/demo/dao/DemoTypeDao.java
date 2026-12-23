package org.farm2.demo.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.demo.domain.DemoType;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 演示分类（单表维护规范树形样例）
 *
 * @author farm2-demo
 */
@Repository
public class DemoTypeDao extends SuperDao {
    @Autowired
    private DemoTypeMapper demoTypeMapper;
    private static String TABLE_NAME = "SPL_DEMO_TYPE";
    private static String PRIMARY_KEY = "ID";

    public DemoType findById(String id) {
        return demoTypeMapper.findById(TABLE_NAME, id);
    }

    public void insert(DemoType demoType) {
        insert(demoTypeMapper, demoType, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(DemoType demoType) {
        update(demoTypeMapper, demoType, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        demoTypeMapper.deleteById(TABLE_NAME, id);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(demoTypeMapper, query, generateSelectFields(DemoType.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(demoTypeMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /**
     * [tree：树形结构使用] 所有子孙节点（TREECODE 前缀匹配，含自身）
     */
    public List<DemoType> findSubNodes(String id) {
        return demoTypeMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }

    /**
     * [tree：树形结构使用] 直接子节点
     */
    public List<DemoType> findByParentId(String parentId) {
        return demoTypeMapper.findByParentId(TABLE_NAME, parentId);
    }
}
