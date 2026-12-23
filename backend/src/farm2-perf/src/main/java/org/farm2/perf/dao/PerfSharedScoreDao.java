package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 共评组当前值（F7 共评组，perf_shared_score）。
 *
 * <p>S1 定义层仅提供通用骨架 CRUD；按业务键/冻结态的专用查询与条件更新随 S3 追加。
 *
 * @author farm2-perf
 */
@Repository
public class PerfSharedScoreDao extends SuperDao {

    @Autowired
    private PerfSharedScoreMapper perfSharedScoreMapper;

    private static final String TABLE_NAME = "PERF_SHARED_SCORE";
    private static final String PRIMARY_KEY = "ID";

    public PerfSharedScore findById(String id) {
        return perfSharedScoreMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfSharedScore entity) {
        insert(perfSharedScoreMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfSharedScore entity) {
        update(perfSharedScoreMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfSharedScoreMapper.deleteById(TABLE_NAME, id);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfSharedScoreMapper, query,
                generateSelectFields(PerfSharedScore.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfSharedScoreMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /** S2 正式侧 Provider 只读：该考核表全部共填当前值行（排序由 Mapper 固定） */
    public java.util.List<PerfSharedScore> listBySheet(String sheetId) {
        return perfSharedScoreMapper.listBySheet(sheetId);
    }

    /** F7-S4 进度看板：周期内全部共评行 */
    public java.util.List<PerfSharedScore> listByCycle(String cycleId) {
        return perfSharedScoreMapper.listByCycle(cycleId);
    }

    /*--------------------------------- S3 共同锁与条件写 ---------------------------------*/

    /** 共同锁：业务键单行 FOR UPDATE（不存在返 null） */
    public PerfSharedScore lockByBiz(String sheetId, String groupId, String indkey, String dynId) {
        return perfSharedScoreMapper.lockByBiz(sheetId, groupId, indkey, dynId);
    }

    /** 共同锁：本考核表全部共评行 FOR UPDATE（固定 ID 序防死锁） */
    public java.util.List<PerfSharedScore> lockBySheet(String sheetId) {
        return perfSharedScoreMapper.lockBySheet(sheetId);
    }

    /** 锁内插入新共评行 */
    public int insertRow(PerfSharedScore row) {
        return perfSharedScoreMapper.insertRow(row);
    }

    /** 冻结守卫条件更新，返 0=定格冲突（调用方转业务异常） */
    public int updateValuesIfNotFrozen(PerfSharedScore row) {
        return perfSharedScoreMapper.updateValuesIfNotFrozen(row);
    }

    /** F7-S4 系统取数窄更新（含来源列），返 0=定格冲突 */
    public int updateSystemRow(PerfSharedScore row) {
        return perfSharedScoreMapper.updateSystemRow(row);
    }

    /** F7-S4 系统撤槽后清理空壳静态行，返删除行数 */
    public int deleteStaticRowIfNotFrozen(String sheetId, String groupId, String indkey) {
        return perfSharedScoreMapper.deleteStaticRowIfNotFrozen(sheetId, groupId, indkey);
    }

    /** 第一位单元删动态行（带冻结守卫），返影响行数 */
    public int deleteDynamicRow(String sheetId, String groupId, String indkey, String dynId) {
        return perfSharedScoreMapper.deleteDynamicRow(sheetId, groupId, indkey, dynId);
    }

    /** 末窗/强停/手动关闭定格（cycle+group），返冻结行数 */
    public int freezeByCycleGroup(String cycleId, String groupId, String now) {
        return perfSharedScoreMapper.freezeByCycleGroup(cycleId, groupId, now);
    }

    /** 重开解冻（sheet+group），返解冻行数 */
    public int unfreezeBySheetGroup(String sheetId, String groupId, String now) {
        return perfSharedScoreMapper.unfreezeBySheetGroup(sheetId, groupId, now);
    }

    /** 周期级联清理 */
    public int deleteByCycleId(String cycleId) {
        return perfSharedScoreMapper.deleteByCycleId(cycleId);
    }

    /** 考核表级联清理 */
    public int deleteBySheetId(String sheetId) {
        return perfSharedScoreMapper.deleteBySheetId(sheetId);
    }

    /*--------------------------------- 刀5a 定格旁路 ---------------------------------*/

    /** 关窗冻结锁集合：cycle+group 下持有共评行的考核表（升序） */
    public java.util.List<String> listSheetIdsByCycleGroup(String cycleId, String groupId) {
        return perfSharedScoreMapper.listSheetIdsByCycleGroup(cycleId, groupId);
    }

    /** 强停冻结锁集合：cycle 下持有共评行的考核表（升序） */
    public java.util.List<String> listSheetIdsByCycle(String cycleId) {
        return perfSharedScoreMapper.listSheetIdsByCycle(cycleId);
    }

    /** 强停：cycle 下持有共评行的共评组（升序） */
    public java.util.List<String> listGroupIdsByCycle(String cycleId) {
        return perfSharedScoreMapper.listGroupIdsByCycle(cycleId);
    }

    /** 手动再关闭定格：按 sheet 冻结，返冻结行数 */
    public int freezeBySheet(String sheetId, String now) {
        return perfSharedScoreMapper.freezeBySheet(sheetId, now);
    }

    /*--------------------------------- 刀5c 级联清理 ---------------------------------*/

    /** 删周期前取全行 ID（附件先销清单） */
    public java.util.List<String> listIdsByCycle(String cycleId) {
        return perfSharedScoreMapper.listIdsByCycle(cycleId);
    }

    /** 移表前取全行 ID */
    public java.util.List<String> listIdsBySheet(String sheetId) {
        return perfSharedScoreMapper.listIdsBySheet(sheetId);
    }
}
