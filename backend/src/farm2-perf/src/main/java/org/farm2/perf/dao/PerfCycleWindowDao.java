package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 周期窗口运行态（P4-F1）
 *
 * @author farm2-perf
 */
@Repository
public class PerfCycleWindowDao extends SuperDao {
    @Autowired
    private PerfCycleWindowMapper perfCycleWindowMapper;
    private static String TABLE_NAME = "PERF_CYCLE_WINDOW";
    private static String PRIMARY_KEY = "ID";

    public PerfCycleWindow findById(String id) {
        return perfCycleWindowMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfCycleWindow entity) {
        insert(perfCycleWindowMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfCycleWindow entity) {
        update(perfCycleWindowMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfCycleWindowMapper.deleteById(TABLE_NAME, id);
    }

    /** R49 周期删除级联 */
    public int deleteByCycleId(String cycleId) {
        return perfCycleWindowMapper.deleteByCycleId(cycleId);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfCycleWindowMapper, query,
                generateSelectFields(PerfCycleWindow.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfCycleWindowMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /** F3-1 锁空预读（L3）：取单元任意态窗口行，无窗返 null */
    public PerfCycleWindow findByUnitAnyState(String cycleId, String unitId) {
        return perfCycleWindowMapper.findByUnitAnyState(cycleId, unitId);
    }
}
