package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.flow.domain.FlowCategory;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 流程分类
 *
 * @author SPL
 */
@Repository
public class FlowCategoryDao extends SuperDao {
    @Autowired
    private FlowCategoryMapper flowCategoryMapper;
    private static String TABLE_NAME = "FLOW_CATEGORY";
    private static String PRIMARY_KEY = "ID";

    public FlowCategory findById(String id) {
        return flowCategoryMapper.findById(TABLE_NAME, id);
    }

    public void insert(FlowCategory entity) {
        insert(flowCategoryMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(FlowCategory entity) {
        update(flowCategoryMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        flowCategoryMapper.deleteById(TABLE_NAME, id);
    }

    /** 查某父节点下有效子分类（树懒加载用，按 SORTCODE） */
    public List<FlowCategory> findByParentid(String parentid) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("PARENTID", parentid, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll())
                .getData(FlowCategory.class);
    }

    /** 全量有效分类（发起中心构建累计计数/子树筛选用，按 SORTCODE） */
    public List<FlowCategory> findAllEnabled() {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("STATE", "1", "="))
                        .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll())
                .getData(FlowCategory.class);
    }

    /** 查某节点的全部子孙（TREECODE 前缀匹配；移动分类后重建子孙 TREECODE 用） */
    public List<FlowCategory> findSubNodes(String id) {
        return flowCategoryMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }

    /** 有效子节点数（树 isLeaf/删除保护用） */
    public int countChildren(String parentid) {
        return countData(DataQuery.getInstance()
                .addRule(new DBRule("PARENTID", parentid, "="))
                .addRule(new DBRule("STATE", "1", "=")));
    }

    public DataResult queryData(DataQuery query) {
        return queryData(flowCategoryMapper, query,
                generateSelectFields(FlowCategory.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(flowCategoryMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
