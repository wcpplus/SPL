package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfCheckin;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 过程沟通（P4-F1；F4 补时间线/清空进度委托）
 *
 * @author farm2-perf
 */
@Repository
public class PerfCheckinDao extends SuperDao {
    @Autowired
    private PerfCheckinMapper perfCheckinMapper;
    private static String TABLE_NAME = "PERF_CHECKIN";
    private static String PRIMARY_KEY = "ID";

    public PerfCheckin findById(String id) {
        return perfCheckinMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfCheckin entity) {
        insert(perfCheckinMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfCheckin entity) {
        update(perfCheckinMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfCheckinMapper.deleteById(TABLE_NAME, id);
    }

    /** R49 周期删除级联 */
    public int deleteByCycleId(String cycleId) {
        return perfCheckinMapper.deleteByCycleId(cycleId);
    }

    /** F4 考核表时间线（STATE=1，按登记时间排序） */
    public List<PerfCheckin> listBySheet(String sheetId) {
        return perfCheckinMapper.listBySheet(sheetId);
    }

    /** F4 显式清空进度（通用 update 跳过 null 列的专用通道） */
    public int clearProgress(String id) {
        return perfCheckinMapper.clearProgress(id);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfCheckinMapper, query,
                generateSelectFields(PerfCheckin.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfCheckinMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
