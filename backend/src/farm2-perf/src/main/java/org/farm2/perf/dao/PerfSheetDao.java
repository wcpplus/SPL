package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 考核表（P4-F1）
 *
 * @author farm2-perf
 */
@Repository
public class PerfSheetDao extends SuperDao {
    @Autowired
    private PerfSheetMapper perfSheetMapper;
    private static String TABLE_NAME = "PERF_SHEET";
    private static String PRIMARY_KEY = "ID";

    public PerfSheet findById(String id) {
        return perfSheetMapper.findById(TABLE_NAME, id);
    }

    /** F7-S3 共同锁：考核表行 FOR UPDATE（必须在事务内调用，不存在返 null） */
    public PerfSheet lockById(String id) {
        return perfSheetMapper.lockById(id);
    }

    /** 一周期一人唯一有效考核表（人才盘点结果钻取按绑定周期+成员精确取） */
    public PerfSheet findByCycleAndObjkey(String cycleId, String memberKey) {
        return perfSheetMapper.findByCycleAndObjkey(cycleId, memberKey);
    }

    /** F3-2a M3：批量取考核表（/mine 富化被评人姓名），空集合短路免非法 IN () */
    public java.util.List<PerfSheet> findByIds(java.util.List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.List.of();
        }
        return perfSheetMapper.findByIds(ids);
    }

    public void insert(PerfSheet entity) {
        insert(perfSheetMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfSheet entity) {
        update(perfSheetMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfSheetMapper.deleteById(TABLE_NAME, id);
    }

    /** R49 周期删除级联 */
    public int deleteByCycleId(String cycleId) {
        return perfSheetMapper.deleteByCycleId(cycleId);
    }

    /** 开窗装配：周期内全部有效考核表 */
    public java.util.List<PerfSheet> listByCycle(String cycleId) {
        return perfSheetMapper.listByCycle(cycleId);
    }

    /** 开窗后考核表 2→3 条件推进（空集合短路，免非法 IN ()） */
    public int advanceToPendingEval(java.util.List<String> ids, String now) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        return perfSheetMapper.advanceToPendingEval(ids, now);
    }

    /** R4d 本人点评面谈列表批量富化；空集合短路免非法 IN ()。 */
    public java.util.List<PerfSheet> findInterviewBriefByIds(java.util.List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.List.of();
        }
        return perfSheetMapper.findInterviewBriefByIds(ids);
    }

    /** R4d 点评面谈完成/重开的正常考核表窄 CAS。 */
    public int completeInterview(String id, String now, String editor) {
        return perfSheetMapper.completeInterview(id, now, editor);
    }

    public int reopenInterview(String id, String now, String editor) {
        return perfSheetMapper.reopenInterview(id, now, editor);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfSheetMapper, query,
                generateSelectFields(PerfSheet.class, "A").ignore("RESULTJSON").getTitles(),
                addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfSheetMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
