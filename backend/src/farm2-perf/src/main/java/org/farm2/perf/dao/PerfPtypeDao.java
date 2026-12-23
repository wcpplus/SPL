package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfPtype;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 考核项目分类（树形）
 *
 * @author farm2-perf
 */
@Repository
public class PerfPtypeDao extends SuperDao {
    @Autowired
    private PerfPtypeMapper perfPtypeMapper;
    private static String TABLE_NAME = "PERF_PTYPE";
    private static String PRIMARY_KEY = "ID";

    public PerfPtype findById(String id) {
        return perfPtypeMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfPtype entity) {
        insert(perfPtypeMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfPtype entity) {
        update(perfPtypeMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfPtypeMapper.deleteById(TABLE_NAME, id);
    }

    /** [tree] 所有子孙（TREECODE 前缀匹配；移动后重建子孙 TREECODE 用） */
    public List<PerfPtype> findSubNodes(String id) {
        return perfPtypeMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }

    /** [tree] 直接子分类（有效，按 SORTCODE 升序） */
    public List<PerfPtype> findByParentid(String parentid) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("PARENTID", parentid, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll())
                .getData(PerfPtype.class);
    }

    /** 清空备注列（通用 update 跳过 null 字段，编辑清空备注用） */
    public void clearNote(String id) {
        perfPtypeMapper.clearNote(TABLE_NAME, id);
    }

    /** 全量有效分类（按 SORTCODE 升序，量级数百不分页；列表行 CATEGORYNAME 回填也用它） */
    public List<PerfPtype> findAllEnabled() {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("STATE", "1", "="))
                        .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll())
                .getData(PerfPtype.class);
    }

    /** 有效子分类数（树 isLeaf/删除保护用） */
    public int countChildren(String parentid) {
        return countData(DataQuery.getInstance()
                .addRule(new DBRule("PARENTID", parentid, "="))
                .addRule(new DBRule("STATE", "1", "=")));
    }

    /** 分类下直属项目数（删除保护用） */
    public int countProjects(String typeId) {
        return countProjectGroup().getOrDefault(typeId, 0);
    }

    /** 各分类项目数（CATEGORYID→计数，树节点徽标用；直属口径） */
    public Map<String, Integer> countProjectGroup() {
        Map<String, Integer> counts = new HashMap<>();
        for (Map<String, Object> row : perfPtypeMapper.countGroupByCategory()) {
            Object categoryId = row.get("CATEGORYID");
            Object cnt = row.get("CNT");
            if (categoryId != null && cnt instanceof Number) {
                counts.put(categoryId.toString(), ((Number) cnt).intValue());
            }
        }
        return counts;
    }

    /** 全部项目数（虚拟根徽标） */
    public int countAllProjects() {
        return countData(DataQuery.getInstance().addRule(new DBRule("STATE", "9", "<>")));
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfPtypeMapper, query,
                generateSelectFields(PerfPtype.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfPtypeMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
