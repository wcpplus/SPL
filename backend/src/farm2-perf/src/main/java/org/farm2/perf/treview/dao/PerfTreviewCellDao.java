package org.farm2.perf.treview.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.treview.domain.PerfTreviewCell;
import org.farm2.tools.db.commons.FarmUUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 人员格位数据访问。
 *
 * @author farm2-perf
 */
@Repository
public class PerfTreviewCellDao extends SuperDao {

    @Autowired
    private PerfTreviewCellMapper mapper;

    private static final String TABLE_NAME = "PERF_TREVIEW_CELL";
    private static final String PRIMARY_KEY = "ID";

    public PerfTreviewCell findById(String id) {
        return mapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfTreviewCell entity) {
        insert(mapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfTreviewCell entity) {
        update(mapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public List<PerfTreviewCell> listByTreview(String treviewId) {
        return mapper.listByTreview(treviewId);
    }

    public PerfTreviewCell findByBiz(String treviewId, String memberKey) {
        return mapper.findByBiz(treviewId, memberKey);
    }

    public int batchInsert(List<PerfTreviewCell> rows) {
        // 手写批量 INSERT 不走 SuperDao 反射，主键需显式生成（否则 ID 为 null）
        for (PerfTreviewCell row : rows) {
            FarmUUID.to(row, PRIMARY_KEY);
        }
        return mapper.batchInsert(rows);
    }

    public int deleteByTreview(String treviewId) {
        return mapper.deleteByTreview(treviewId);
    }

    public int deleteByMember(String treviewId, String memberKey) {
        return mapper.deleteByMember(treviewId, memberKey);
    }

    public int casUpdateCurrent(String id, String curx, String cury, String sourcetype,
                                Integer expectedRevision, String now, String editor) {
        return mapper.casUpdateCurrent(id, curx, cury, sourcetype, expectedRevision, now, editor);
    }

    public int casRecalcRow(PerfTreviewCell c, Integer expectedRevision, String now, String editor) {
        return mapper.casRecalcRow(c.getId(), c.getGradex(), c.getGradey(), c.getMissx(), c.getMissy(),
                c.getOrigx(), c.getOrigy(), c.getCurx(), c.getCury(), c.getSourcetype(),
                expectedRevision, now, editor);
    }
}
