package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfScore;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 评分明细（P4-F1）
 *
 * @author farm2-perf
 */
@Repository
public class PerfScoreDao extends SuperDao {
    @Autowired
    private PerfScoreMapper perfScoreMapper;
    private static String TABLE_NAME = "PERF_SCORE";
    private static String PRIMARY_KEY = "ID";

    public PerfScore findById(String id) {
        return perfScoreMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfScore entity) {
        insert(perfScoreMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfScore entity) {
        update(perfScoreMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfScoreMapper.deleteById(TABLE_NAME, id);
    }

    /** R49 周期删除级联 */
    public int deleteByCycleId(String cycleId) {
        return perfScoreMapper.deleteByCycleId(cycleId);
    }

    /** F6-4 系统票 upsert（RATERKEY=NONE，插入即已提交未定格，uk 幂等） */
    public int upsertSystemRow(PerfScore row) {
        return perfScoreMapper.upsertSystemRow(row);
    }

    /** F6-5 M2 撤票（单指标）：物理删未定格系统票，返删除行数（0 合法） */
    public int retractSystemTicket(String sheetId, String unitId, String indKey) {
        return perfScoreMapper.retractSystemTicket(sheetId, unitId, indKey);
    }

    /** F6-5 M2 撤票（整单元，SKIP 结局用）：物理删该单元全部未定格系统票 */
    public int retractSystemTicketsByUnit(String sheetId, String unitId) {
        return perfScoreMapper.retractSystemTicketsByUnit(sheetId, unitId);
    }

    /** F6-5 重采破冻结：系统票 FROZEN 1→0，返翻行数（0 合法） */
    public int unfreezeSystemByUnit(String sheetId, String unitId, String now) {
        return perfScoreMapper.unfreezeSystemByUnit(sheetId, unitId, now);
    }

    /** F6-5 重采审计前后值快照：该单元全部系统票（含定格） */
    public List<PerfScore> listSystemTicketsByUnit(String sheetId, String unitId) {
        return perfScoreMapper.listSystemTicketsByUnit(sheetId, unitId);
    }

    /** F6-5 进度看板四态：周期内全部系统票，服务层内存聚合 */
    public List<PerfScore> listSystemTicketsByCycle(String cycleId) {
        return perfScoreMapper.listSystemTicketsByCycle(cycleId);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfScoreMapper, query,
                generateSelectFields(PerfScore.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfScoreMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
