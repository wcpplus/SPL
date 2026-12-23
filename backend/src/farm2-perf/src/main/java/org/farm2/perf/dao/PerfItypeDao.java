package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfItype;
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
 * 指标分类（树形）
 *
 * @author farm2-perf
 */
@Repository
public class PerfItypeDao extends SuperDao {
    @Autowired
    private PerfItypeMapper perfItypeMapper;
    private static String TABLE_NAME = "PERF_ITYPE";
    private static String PRIMARY_KEY = "ID";

    public PerfItype findById(String id) {
        return perfItypeMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfItype entity) {
        insert(perfItypeMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfItype entity) {
        update(perfItypeMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfItypeMapper.deleteById(TABLE_NAME, id);
    }

    /** [tree：树形结构使用] 所有子孙（TREECODE 前缀匹配；移动分类后重建子孙 TREECODE 用） */
    public List<PerfItype> findSubNodes(String id) {
        return perfItypeMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }

    /** [tree：树形结构使用] 直接子分类（有效，按 SORTCODE 升序） */
    public List<PerfItype> findByParentid(String parentid) {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("PARENTID", parentid, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll())
                .getData(PerfItype.class);
    }

    /** 清空备注列（通用 update 跳过 null 字段，编辑清空备注用） */
    public void clearNote(String id) {
        perfItypeMapper.clearNote(TABLE_NAME, id);
    }

    /** 全量有效分类（按 SORTCODE 升序，量级数百不分页） */
    public List<PerfItype> findAllEnabled() {
        return queryData(DataQuery.getInstance()
                        .addRule(new DBRule("STATE", "1", "="))
                        .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll())
                .getData(PerfItype.class);
    }

    /** 有效子分类数（树 isLeaf/删除保护用） */
    public int countChildren(String parentid) {
        return countData(DataQuery.getInstance()
                .addRule(new DBRule("PARENTID", parentid, "="))
                .addRule(new DBRule("STATE", "1", "=")));
    }

    /** 分类被指标引用数（perf_itype_rel 多对多，删除保护用；直属，不含子孙分类） */
    public int countIndicatorRefs(String typeId) {
        return (int) perfItypeMapper.findAllRefTypeids().stream().filter(typeId::equals).count();
    }

    /** 各分类指标数（TYPEID→计数，树节点徽标用；直属口径，不做后代累计） */
    public Map<String, Integer> countIndicatorRefGroup() {
        Map<String, Integer> counts = new HashMap<>();
        for (String typeId : perfItypeMapper.findAllRefTypeids()) {
            counts.merge(typeId, 1, Integer::sum);
        }
        return counts;
    }

    /** 全部未删除指标数（虚拟根徽标） */
    public int countAllIndicators() {
        return perfItypeMapper.countAllIndicators();
    }

    /** 未分类指标数（「未分类」虚拟节点徽标；无任何有效 rel 归属的有效指标） */
    public int countUncategorizedIndicators() {
        return perfItypeMapper.countUncategorizedIndicators();
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfItypeMapper, query,
                generateSelectFields(PerfItype.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfItypeMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
