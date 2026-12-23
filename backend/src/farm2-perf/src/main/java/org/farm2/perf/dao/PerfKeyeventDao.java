package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfKeyevent;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 关键事件（P4-F1）
 *
 * @author farm2-perf
 */
@Repository
public class PerfKeyeventDao extends SuperDao {
    @Autowired
    private PerfKeyeventMapper perfKeyeventMapper;
    private static String TABLE_NAME = "PERF_KEYEVENT";
    private static String PRIMARY_KEY = "ID";

    public PerfKeyevent findById(String id) {
        return perfKeyeventMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfKeyevent entity) {
        insert(perfKeyeventMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfKeyevent entity) {
        update(perfKeyeventMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfKeyeventMapper.deleteById(TABLE_NAME, id);
    }

    /** R49 周期删除级联 */
    public int deleteByCycleId(String cycleId) {
        return perfKeyeventMapper.deleteByCycleId(cycleId);
    }

    /** F4 考核表事件时间线（STATE=1，按事件日排序；单参版，引擎双参版 listBySheet 保留不动） */
    public java.util.List<PerfKeyevent> listBySheetId(String sheetId) {
        return perfKeyeventMapper.listBySheetId(sheetId);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfKeyeventMapper, query,
                generateSelectFields(PerfKeyevent.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfKeyeventMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
