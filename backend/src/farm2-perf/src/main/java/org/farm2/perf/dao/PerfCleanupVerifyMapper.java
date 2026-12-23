package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 删周期零残留核验（R3d 刀2，详设 §9.10）：只读，不参与删除，只在删主表前汇总
 * 全部按 CYCLEID 清理的子表残留计数。表名为 SQL 内写死的常量字面量，无注入面。
 *
 * <p>每行 Map：T=表名、N=该周期残留行数；服务层任一行 N&gt;0 即判残留、整笔回滚。
 * 不含 PERF_APPEAL_LOG（只挂 APPEALID 无 CYCLEID）与 PERF_RSNAPSHOT_CHUNK（按属主），
 * 这两类由 {@link PerfResultVersionCleanupService} 与申诉级联门面做属主断言。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfCleanupVerifyMapper {

    @Select("SELECT 'PERF_SCORE' T, COUNT(1) N FROM PERF_SCORE WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_CHECKIN', COUNT(1) FROM PERF_CHECKIN WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_KEYEVENT', COUNT(1) FROM PERF_KEYEVENT WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_DYNITEM', COUNT(1) FROM PERF_DYNITEM WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_ETASK', COUNT(1) FROM PERF_ETASK WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_RESOLVE_FAIL', COUNT(1) FROM PERF_RESOLVE_FAIL WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_RATER_LIST', COUNT(1) FROM PERF_RATER_LIST WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_CYCLE_WINDOW', COUNT(1) FROM PERF_CYCLE_WINDOW WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_RVERSION_ITEM', COUNT(1) FROM PERF_RVERSION_ITEM WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_RVERSION', COUNT(1) FROM PERF_RVERSION WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_RECALC_RETRY', COUNT(1) FROM PERF_RECALC_RETRY WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_APPEAL', COUNT(1) FROM PERF_APPEAL WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_PUBLIC', COUNT(1) FROM PERF_PUBLIC WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_SHARED_SCORE', COUNT(1) FROM PERF_SHARED_SCORE WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_RRUN', COUNT(1) FROM PERF_RRUN WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_INTERVIEW', COUNT(1) FROM PERF_INTERVIEW WHERE CYCLEID=#{cycleId} "
            + "UNION ALL SELECT 'PERF_SHEET', COUNT(1) FROM PERF_SHEET WHERE CYCLEID=#{cycleId}")
    List<Map<String, Object>> listResidueCounts(@Param("cycleId") String cycleId);
}
