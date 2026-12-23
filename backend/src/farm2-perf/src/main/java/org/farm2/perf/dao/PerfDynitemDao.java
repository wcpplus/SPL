package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 动态指标行（P4-F1）
 *
 * @author farm2-perf
 */
@Repository
public class PerfDynitemDao extends SuperDao {
    @Autowired
    private PerfDynitemMapper perfDynitemMapper;
    private static String TABLE_NAME = "PERF_DYNITEM";
    private static String PRIMARY_KEY = "ID";

    public PerfDynitem findById(String id) {
        return perfDynitemMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfDynitem entity) {
        insert(perfDynitemMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfDynitem entity) {
        update(perfDynitemMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfDynitemMapper.deleteById(TABLE_NAME, id);
    }

    /** R49 周期删除级联 */
    public int deleteByCycleId(String cycleId) {
        return perfDynitemMapper.deleteByCycleId(cycleId);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfDynitemMapper, query,
                generateSelectFields(PerfDynitem.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfDynitemMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
