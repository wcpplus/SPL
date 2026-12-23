package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfInterview;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/** P6-8 单方版点评面谈数据访问；所有窄SQL保持真实Mapper唯一来源。 */
@Repository
public class PerfInterviewDao extends SuperDao {

    private static final String TABLE_NAME = "PERF_INTERVIEW";
    private static final String PRIMARY_KEY = "ID";
    @Autowired
    private PerfInterviewMapper interviewMapper;

    public void insert(PerfInterview entity) {
        insert(interviewMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public PerfInterview findById(String id) { return interviewMapper.findById(TABLE_NAME, id); }
    public PerfInterview findBySheetId(String sheetId) { return interviewMapper.findBySheetId(sheetId); }
    public PerfInterview lockById(String id) { return interviewMapper.lockById(id); }
    public PerfInterview lockBySheetId(String sheetId) { return interviewMapper.lockBySheetId(sheetId); }
    public List<PerfInterview> findByCycleId(String cycleId) { return interviewMapper.findByCycleId(cycleId); }
    public List<PerfInterview> findParticipantPage(String login, String cycleId, String keyword, long offset, int size) {
        return interviewMapper.findParticipantPage(login, cycleId, keyword, offset, size);
    }
    public int countParticipant(String login, String cycleId, String keyword) {
        return interviewMapper.countParticipant(login, cycleId, keyword);
    }

    /** P6-4 门户 E2：按周期集合批量取点评面谈参与摘要（Map 大写列）。 */
    public List<java.util.Map<String, Object>> findParticipantBrief(String login, List<String> cycleIds) {
        return interviewMapper.findParticipantBrief(login, cycleIds);
    }

    /** P6-9 门户员工待办：我作为点评人未提交完成的明细（Map 大写列）。 */
    public List<java.util.Map<String, Object>> findMyPendingInterviews(String login) {
        return interviewMapper.findMyPendingInterviews(login);
    }

    /** P6-9 HR 全局待办：按周期汇总未完成数（含点评人空缺缺口），Map 大写列 CYCLEID/CNT。 */
    public List<java.util.Map<String, Object>> countPendingGroupByCycle() {
        return interviewMapper.countPendingGroupByCycle();
    }
    public int saveRaterContent(String id, String content, boolean changed, String intvDate,
                                Integer expectedRev, String now, String editor) {
        return interviewMapper.saveRaterContent(id, content, changed, intvDate, expectedRev, now, editor);
    }
    public int fillMissingInterviewer(String id, String key, String name, String now, String editor) {
        return interviewMapper.fillMissingInterviewer(id, key, name, now, editor);
    }
    public int signRater(String id, Integer rev, String hash, Integer expectedRev, String now, String editor) {
        return interviewMapper.signRater(id, rev, hash, expectedRev, now, editor);
    }
    public int complete(String id, String now, String editor) { return interviewMapper.complete(id, now, editor); }
    public int reopen(String id, String now, String editor) {
        return interviewMapper.reopen(id, now, editor);
    }
    public int deleteByCycleId(String cycleId) { return interviewMapper.deleteByCycleId(cycleId); }
    public int deleteByInterviewId(String id) { return interviewMapper.deleteByInterviewId(id); }
    public int batchInsert(List<PerfInterview> rows) { return interviewMapper.batchInsert(rows); }
}
