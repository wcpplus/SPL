package org.farm2.perf.treview.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.treview.domain.PerfTreviewAudit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 盘点留痕数据访问（只追加；插入走 SuperDao 反射）。
 *
 * @author farm2-perf
 */
@Repository
public class PerfTreviewAuditDao extends SuperDao {

    @Autowired
    private PerfTreviewAuditMapper mapper;

    private static final String TABLE_NAME = "PERF_TREVIEW_AUDIT";
    private static final String PRIMARY_KEY = "ID";

    public void insert(PerfTreviewAudit entity) {
        insert(mapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public List<PerfTreviewAudit> listByTreview(String treviewId) {
        return mapper.listByTreview(treviewId);
    }

    public List<PerfTreviewAudit> listByMember(String treviewId, String memberKey) {
        return mapper.listByMember(treviewId, memberKey);
    }

    public int deleteByTreview(String treviewId) {
        return mapper.deleteByTreview(treviewId);
    }
}
