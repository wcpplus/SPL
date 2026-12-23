package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/**
 * 战略目标
 *
 * @author farm2-perf
 */
@Repository
public class PerfTargetDao extends SuperDao {
    @Autowired
    private PerfTargetMapper perfTargetMapper;
    private static String TABLE_NAME = "PERF_TARGET";
    private static String PRIMARY_KEY = "ID";

    public PerfTarget findById(String id) {
        return perfTargetMapper.findById(TABLE_NAME, id);
    }

    /** F1b D-74：批量按 ID 取有效目标（空集合短路） */
    public List<PerfTarget> findByIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return perfTargetMapper.findByIds(ids);
    }

    public void insert(PerfTarget entity) {
        insert(perfTargetMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfTarget entity) {
        update(perfTargetMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfTargetMapper.deleteById(TABLE_NAME, id);
    }

    /** [tree：树形结构使用] 所有子孙（TREECODE 前缀匹配） */
    public List<PerfTarget> findSubNodes(String id) {
        return perfTargetMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }

    /** [tree：树形结构使用] 直接子节点 */
    public List<PerfTarget> findByParentId(String parentId) {
        return perfTargetMapper.findByParentId(TABLE_NAME, parentId);
    }

    /** 目标被指标绑定的数量（删除保护用） */
    public int countIndicatorRefs(String targetId) {
        return perfTargetMapper.countIndicatorRefs(targetId);
    }

    /** 目标绑定的指标（ID+NAME，事件载荷用） */
    public List<Map<String, Object>> findIndicatorsByTarget(String targetId) {
        return perfTargetMapper.findIndicatorsByTarget(targetId);
    }

    /** 目标的对齐关系数量（级联清理留痕用） */
    public int countAlignsByTarget(String targetId) {
        return perfTargetMapper.countAlignsByTarget(targetId);
    }

    /** 级联删除目标的对齐关系 */
    public int deleteAlignsByTarget(String targetId) {
        return perfTargetMapper.deleteAlignsByTarget(targetId);
    }

    /**
     * 目标地图/选择器数据：未删除目标全量（SORTCODE 升序，量级数百不分页）。
     * 注意 setCount(false) 只关闭计数查询、不取消分页（DataQuery 默认 pageSize=10），
     * 全量必须显式 setPageSizeAll()，否则地图只回前 10 个节点（2026-10-23 实踩）
     */
    public List<PerfTarget> findAllForMap() {
        return queryData(DataQuery.getInstance()
                        .addRule(new org.farm2.tools.db.commons.DBRule("STATE", "9", "<>"))
                        .addSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC))
                        .setCount(false).setPageSizeAll())
                .getData(PerfTarget.class);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfTargetMapper, query,
                generateSelectFields(PerfTarget.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfTargetMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
