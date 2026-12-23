package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 评价任务（P4-F1）
 *
 * @author farm2-perf
 */
@Repository
public class PerfEtaskDao extends SuperDao {
    @Autowired
    private PerfEtaskMapper perfEtaskMapper;
    private static String TABLE_NAME = "PERF_ETASK";
    private static String PRIMARY_KEY = "ID";

    public PerfEtask findById(String id) {
        return perfEtaskMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfEtask entity) {
        insert(perfEtaskMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfEtask entity) {
        update(perfEtaskMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfEtaskMapper.deleteById(TABLE_NAME, id);
    }

    /** R49 周期删除级联 */
    public int deleteByCycleId(String cycleId) {
        return perfEtaskMapper.deleteByCycleId(cycleId);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfEtaskMapper, query,
                generateSelectFields(PerfEtask.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfEtaskMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /**
     * F3-1 同任务写串行锁（代码审查 S2）：事务内 FOR UPDATE，必须在 @Transactional 中调用。
     */
    public PerfEtask lockById(String id) {
        return perfEtaskMapper.lockById(id);
    }
}
