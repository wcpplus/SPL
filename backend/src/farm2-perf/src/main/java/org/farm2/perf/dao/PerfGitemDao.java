package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 挂接指标（F4：/design 合并、同组位次重排、删组保护计数、删指标拦截、删项目级联）
 *
 * @author farm2-perf
 */
@Repository
public class PerfGitemDao extends SuperDao {
    @Autowired
    private PerfGitemMapper perfGitemMapper;
    private static final String TABLE_NAME = "PERF_GITEM";
    private static final String PRIMARY_KEY = "ID";

    public PerfGitem findById(String id) {
        return perfGitemMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfGitem entity) {
        insert(perfGitemMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfGitem entity) {
        update(perfGitemMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfGitemMapper.deleteById(TABLE_NAME, id);
    }

    public List<PerfGitem> findAllByProject(String projectId) {
        return perfGitemMapper.findAllByProject(projectId);
    }

    public List<PerfGitem> findByGroup(String groupId) {
        return perfGitemMapper.findByGroup(groupId);
    }

    public PerfGitem findByGroupAndInd(String groupId, String indid) {
        return perfGitemMapper.findByGroupAndInd(groupId, indid);
    }

    /**删组级联：物理删除组内全部挂接*/
    public int deleteByGroupId(String groupId) {
        return perfGitemMapper.deleteByGroupId(groupId);
    }

    public int countByIndid(String indid) {
        return perfGitemMapper.countByIndid(indid);
    }

    /**
     * 批量统计指标的引用方案数（方案去重）：键=指标 ID，值=有效方案数；
     * 无引用的指标不出现在 Map 中，调用端按缺省 0 处理。空集合短路不发 IN () 语句。
     */
    public java.util.Map<String, Integer> countRefProjects(java.util.Collection<String> indIds) {
        java.util.Map<String, Integer> counts = new java.util.HashMap<>();
        if (indIds == null || indIds.isEmpty()) {
            return counts;
        }
        for (java.util.Map<String, Object> row : perfGitemMapper.countRefProjectsByIndIds(indIds)) {
            Object indid = row.get("INDID");
            Object cnt = row.get("REFCOUNT");
            if (indid != null && cnt instanceof Number) {
                counts.put(indid.toString(), ((Number) cnt).intValue());
            }
        }
        return counts;
    }

    /** 指标的引用方案明细行（方案×评价组粒度，Service 按 PROJECTID 分组） */
    public List<java.util.Map<String, Object>> findRefProjectRows(String indid) {
        return perfGitemMapper.findRefProjectRows(indid);
    }

    public void clearWeight(String id) {
        perfGitemMapper.clearWeight(id);
    }

    public void clearAggrfunc(String id) {
        perfGitemMapper.clearAggrfunc(id);
    }

    public void clearTargetjson(String id) {
        perfGitemMapper.clearTargetjson(id);
    }

    public void clearMapjson(String id) {
        perfGitemMapper.clearMapjson(id);
    }

    /**R13 清空挂接级得分公式覆盖（回退指标库公式）*/
    public void clearScoreformula(String id) {
        perfGitemMapper.clearScoreformula(id);
    }

    public void clearVetojson(String id) {
        perfGitemMapper.clearVetojson(id);
    }

    public int deleteByProjectId(String projectId) {
        return perfGitemMapper.deleteByProjectId(projectId);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfGitemMapper, query,
                generateSelectFields(PerfGitem.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }
}
