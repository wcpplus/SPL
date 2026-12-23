package org.farm2.perf.treview.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.treview.domain.PerfTreviewMember;
import org.farm2.tools.db.commons.FarmUUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 盘点成员数据访问。
 *
 * @author farm2-perf
 */
@Repository
public class PerfTreviewMemberDao extends SuperDao {

    @Autowired
    private PerfTreviewMemberMapper mapper;

    private static final String TABLE_NAME = "PERF_TREVIEW_MEMBER";
    private static final String PRIMARY_KEY = "ID";

    public PerfTreviewMember findById(String id) {
        return mapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfTreviewMember entity) {
        insert(mapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfTreviewMember entity) {
        update(mapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public List<PerfTreviewMember> listByTreview(String treviewId) {
        return mapper.listByTreview(treviewId);
    }

    public List<PerfTreviewMember> listActiveByTreview(String treviewId) {
        return mapper.listActiveByTreview(treviewId);
    }

    public PerfTreviewMember findByBiz(String treviewId, String memberKey) {
        return mapper.findByBiz(treviewId, memberKey);
    }

    public int batchInsert(List<PerfTreviewMember> rows) {
        // 手写批量 INSERT 不走 SuperDao 反射，主键需显式生成（否则 ID 为 null）
        for (PerfTreviewMember row : rows) {
            FarmUUID.to(row, PRIMARY_KEY);
        }
        return mapper.batchInsert(rows);
    }

    public int reactivate(PerfTreviewMember entity, String now, String editor) {
        return mapper.reactivate(entity.getId(), entity.getNamesnap(), entity.getOrgnamesnap(),
                entity.getPostnamesnap(), entity.getJoinsource(), now, editor);
    }

    public int softRemove(String id, String now, String editor) {
        return mapper.softRemove(id, now, editor);
    }

    public int batchSoftRemove(String treviewId, List<String> memberKeys, String now, String editor) {
        return mapper.batchSoftRemove(treviewId, memberKeys, now, editor);
    }

    public int deleteByTreview(String treviewId) {
        return mapper.deleteByTreview(treviewId);
    }
}
