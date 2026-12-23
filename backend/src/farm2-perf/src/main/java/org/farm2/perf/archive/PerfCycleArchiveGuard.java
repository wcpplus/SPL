package org.farm2.perf.archive;

import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.domain.PerfCycle;

/** 归档统一读写守卫；统计报表和历史计算白名单不得调用本拒绝口。 */
public final class PerfCycleArchiveGuard {
    private PerfCycleArchiveGuard() {
    }

    public static PerfCycle requireNotArchived(PerfCycle cycle) {
        if (cycle == null) {
            throw new IllegalStateException("考核周期不存在");
        }
        if ("1".equals(cycle.getArchstate())) {
            throw new IllegalStateException("周期已归档，数据已离盘并彻底冻结");
        }
        return cycle;
    }

    /** 写事务内锁周期并复查；调用方必须持有事务，与归档共用同一把行锁。 */
    public static PerfCycle lockAndRequireNotArchived(PerfCycleDao cycleDao, String cycleId) {
        return requireNotArchived(cycleDao.lockById(cycleId));
    }
}
