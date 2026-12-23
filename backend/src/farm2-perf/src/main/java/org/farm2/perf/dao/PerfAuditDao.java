package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.archive.PerfArchiveCatalog;
import org.farm2.perf.domain.PerfAudit;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 统一审计日志
 *
 * @author farm2-perf
 */
@Repository
public class PerfAuditDao extends SuperDao {
    @Autowired
    private PerfAuditMapper perfAuditMapper;
    private static String TABLE_NAME = "PERF_AUDIT";
    private static String PRIMARY_KEY = "ID";

    public void insert(PerfAudit entity) {
        insert(perfAuditMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfAuditMapper, query,
                generateSelectFields(PerfAudit.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfAuditMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /**
     * 删周期级联清理本周期归属审计（永久 CYCLEID 直配＋升级前空 CYCLEID 反查兜底）。
     * 审计表只追加纪律的唯一例外，仅 PerfCycleServiceImpl.deleteCycle 状态闸后第一步调用。
     *
     * @return 实际删除行数
     */
    public int deleteCycleScoped(String cycleId) {
        return perfAuditMapper.deleteCycleScoped(cycleId,
                PerfArchiveCatalog.mybatisAuditPredicateWithLogs());
    }
}
