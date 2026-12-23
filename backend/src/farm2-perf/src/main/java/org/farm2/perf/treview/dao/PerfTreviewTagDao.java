package org.farm2.perf.treview.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.treview.domain.PerfTreviewTag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 人员标签关联数据访问（贴标功能第三刀实现，本刀仅通用 CRUD 占位）。
 *
 * @author farm2-perf
 */
@Repository
public class PerfTreviewTagDao extends SuperDao {

    @Autowired
    private PerfTreviewTagMapper mapper;

    private static final String TABLE_NAME = "PERF_TREVIEW_TAG";
    private static final String PRIMARY_KEY = "ID";

    public void insert(PerfTreviewTag entity) {
        insert(mapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfTreviewTag entity) {
        update(mapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public List<PerfTreviewTag> listByMember(String treviewId, String memberKey) {
        return mapper.listByMember(treviewId, memberKey);
    }

    public List<PerfTreviewTag> listActiveByTreview(String treviewId) {
        return mapper.listActiveByTreview(treviewId);
    }

    public int softRemove(String id, String now, String editor) {
        return mapper.softRemove(id, now, editor);
    }

    public int reactivate(String id, String tagName, String now, String editor) {
        return mapper.reactivate(id, tagName, now, editor);
    }

    public int softRemoveByMember(String treviewId, String memberKey, String now, String editor) {
        return mapper.softRemoveByMember(treviewId, memberKey, now, editor);
    }

    public int deleteByTreview(String treviewId) {
        return mapper.deleteByTreview(treviewId);
    }
}
