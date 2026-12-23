package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 考核周期（P4-F1）
 *
 * @author farm2-perf
 */
@Repository
public class PerfCycleDao extends SuperDao {
    @Autowired
    private PerfCycleMapper perfCycleMapper;
    private static String TABLE_NAME = "PERF_CYCLE";
    private static String PRIMARY_KEY = "ID";

    public PerfCycle findById(String id) {
        return perfCycleMapper.findById(TABLE_NAME, id);
    }

    /** F3-2a M3：批量取周期名称（/mine 富化），空集合短路免非法 IN () */
    public java.util.List<PerfCycle> findByIds(java.util.List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.List.of();
        }
        return perfCycleMapper.findByIds(ids);
    }

    /** 申诉列表方案名富化：批量取周期→项目 ID（ID/PROJECTID 两列窄查），空集合短路 */
    public java.util.List<PerfCycle> findProjectIdByIds(java.util.List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.List.of();
        }
        return perfCycleMapper.findProjectIdByIds(ids);
    }

    /** 申诉处理台任务列表专用：ID/NAME 两列外补 CSTATE（writable 派生与只读原因要用），空集合短路。 */
    public java.util.List<PerfCycle> findIdNameCstateByIds(java.util.List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.List.of();
        }
        return perfCycleMapper.findIdNameCstateByIds(ids);
    }

    /** 结果列表等次翻译专用：必须读取 CONFJSON，不能复用 findByIds 的 ID/NAME 两列窄查。 */
    public java.util.List<PerfCycle> findSnapshotsByIds(java.util.List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.List.of();
        }
        return perfCycleMapper.findSnapshotsByIds(ids);
    }

    public void insert(PerfCycle entity) {
        insert(perfCycleMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfCycle entity) {
        update(perfCycleMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfCycleMapper.deleteById(TABLE_NAME, id);
    }

    public DataResult queryData(DataQuery query) {
        //列表不捞 CONFJSON（mediumtext，每行可达数百 KB；详设 §5.4），详情走 findById
        return queryData(perfCycleMapper, query,
                generateSelectFields(PerfCycle.class, "A").ignore("CONFJSON").ignore("RESULTEXTJSON")
                        .ignore("ARCHSUMMARYJSON").ignore("ARCHPACKPATH").getTitles(),
                addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfCycleMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /** 活动周期（ACTIVEGUARD='1'，至多一条） */
    public PerfCycle findActiveByProject(String projectId) {
        return perfCycleMapper.findActiveByProject(projectId);
    }

    /** 终态同名周期数（重启后缀取值） */
    public int countTerminalSameName(String projectId, String name) {
        return perfCycleMapper.countTerminalSameName(projectId, name);
    }

    /** 同项目其他周期 ISLATEST 翻 0（含强停保留者） */
    public int flipOthersLatest(String projectId, String excludeCycleId, String now) {
        return perfCycleMapper.flipOthersLatest(projectId, excludeCycleId, now);
    }

    /** 强停（F1-5）：CSTATE→8 + ACTIVEGUARD 置 NULL（专用 SET NULL SQL）；返回 0=状态不满足 */
    public int stopCycle(String cycleId, String now, String editor) {
        return perfCycleMapper.stopCycle(cycleId, now, editor);
    }

    /** 刀5 审查 M2：周期行 FOR UPDATE（纠错与强停串行化），不存在/已删返 null */
    public PerfCycle lockById(String cycleId) {
        return perfCycleMapper.lockById(cycleId);
    }

    /** R4a 补发标志：同项目考核期间更晚的已发布周期数（>0 即当前为补发旧周期） */
    public int countLaterPublished(String projectId, String endDate, String cycleId) {
        return perfCycleMapper.countLaterPublished(projectId, endDate, cycleId);
    }

    /** R4a 自动发布扫描候选：双期限均到期的公示周期（批 50） */
    public java.util.List<PerfCycle> listPublishDueCycles(String now) {
        return perfCycleMapper.listPublishDueCycles(now);
    }

    /** R4a 正式发布窄 CAS（6→7，写 PUBLISHTIME、清 ACTIVEGUARD=NULL），返 0=并发已推进 */
    public int publishCycle(String cycleId, String now, String editor) {
        return perfCycleMapper.publishCycle(cycleId, now, editor);
    }

    /** 各项目当前归档档周期数（0非归档/1已归档）。 */
    public java.util.List<java.util.Map<String, Object>> countByProject(String archiveScope) {
        return perfCycleMapper.countByProject(archiveScope);
    }

    /** 首组开窗周期 3→4 条件推进（返 0=已在进行中，幂等） */
    public int advanceCycleToEval(String cycleId, String now) {
        return perfCycleMapper.advanceCycleToEval(cycleId, now);
    }

    /** F1b 确认列表富化：ID/NAME/CONFIRMDEADLINE 窄查，空集合短路免非法 IN () */
    public java.util.List<PerfCycle> findConfirmBriefByIds(java.util.List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.List.of();
        }
        return perfCycleMapper.findConfirmBriefByIds(ids);
    }

    /** F1b 全表确认齐→周期 2→3（原子 NOT EXISTS，尚有未确认表返 0，幂等） */
    public int advanceCycleIfAllConfirmed(String cycleId, String now) {
        return perfCycleMapper.advanceCycleIfAllConfirmed(cycleId, now);
    }

    /*--------------------------------- P6-4 门户 HR 视图（E3/E4） ---------------------------------*/

    /** E3：按 CSTATE 六档（2~7）统计进行中周期数（ST/CNT Map 行，缺档不返行）。 */
    public java.util.List<java.util.Map<String, Object>> countGroupByCstate() {
        return perfCycleMapper.countGroupByCstate();
    }

    /** E4：进行中周期动态条件总数（与分页行同谓词）。 */
    public int countActivePortalCycles(org.farm2.perf.dto.cycle.ActiveCycleQuery query) {
        return perfCycleMapper.countActivePortalCycles(query);
    }

    /** E4：进行中周期轻量分页行（窄列，不含 CONFJSON；含项目名与参与人数）。 */
    public java.util.List<org.farm2.perf.dto.cycle.ActiveCycleRowView> pageActivePortalCycles(
            org.farm2.perf.dto.cycle.ActiveCycleQuery query, int pageSize, int offset) {
        return perfCycleMapper.pageActivePortalCycles(query, pageSize, offset);
    }
}
