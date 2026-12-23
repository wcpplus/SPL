package org.farm2.perf.treview.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.treview.domain.CycleGradeRow;
import org.farm2.perf.treview.domain.CycleOptionRow;
import org.farm2.perf.treview.domain.PerfTreview;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 盘点项目主表数据访问。通用 CRUD 走 SuperDao 反射，周期查询委托 Mapper。
 *
 * @author farm2-perf
 */
@Repository
public class PerfTreviewDao extends SuperDao {

    @Autowired
    private PerfTreviewMapper perfTreviewMapper;

    private static final String TABLE_NAME = "PERF_TREVIEW";
    private static final String PRIMARY_KEY = "ID";

    public PerfTreview findById(String id) {
        return perfTreviewMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfTreview entity) {
        insert(perfTreviewMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfTreview entity) {
        update(perfTreviewMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    /** 物理删除主表行（仅作废项目批量清理用） */
    public void physicalDelete(String id) {
        perfTreviewMapper.deleteById(TABLE_NAME, id);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfTreviewMapper, query,
                generateSelectFields(PerfTreview.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfTreviewMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public List<CycleOptionRow> listPublishedGradeCycles() {
        return perfTreviewMapper.listPublishedGradeCycles();
    }

    public String findCycleGradeJson(String cycleId) {
        return perfTreviewMapper.findCycleGradeJson(cycleId);
    }

    public List<CycleOptionRow> cyclePage(String keyword, String projectId, List<String> projectIds,
                                          boolean emptyResult, long offset, int pageSize) {
        return perfTreviewMapper.cyclePage(keyword, projectId, projectIds, emptyResult, offset, pageSize);
    }

    public int cyclePageCount(String keyword, String projectId, List<String> projectIds, boolean emptyResult) {
        return perfTreviewMapper.cyclePageCount(keyword, projectId, projectIds, emptyResult);
    }

    public List<CycleGradeRow> listCycleGradeRows(String cycleId) {
        return perfTreviewMapper.listCycleGradeRows(cycleId);
    }
}
