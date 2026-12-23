package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfRecalcRetry;

import java.util.List;

/**
 * 重算失败自动重试队列（F5，D-82）。
 * uk_perf_recalc_retry_active(SHEETID,ACTIVEGUARD) 保证同表同时只有一条活跃行；
 * 待人工行 ACTIVEGUARD=NULL，MySQL 唯一索引允许多个 NULL，不阻塞同表新活跃行。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfRecalcRetryMapper extends SuperMapper<PerfRecalcRetry> {

    /**
     * 入队（upsert）：同表已有活跃行撞 uk 时刷新错误摘要与下次重试时刻，
     * RETRYCOUNT 不累加（次数只在一次真正的重试失败后由 incrementFailure 涨）。
     */
    @Insert("INSERT INTO PERF_RECALC_RETRY "
            + "(ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,SHEETID,CYCLEID,RETRYCOUNT,RSTATUS,"
            + "LASTERROR,NEXTRETRYTIME,ACTIVEGUARD) "
            + "SELECT #{id},#{now},#{now},'SYSTEM','SYSTEM','1',#{sheetId},#{cycleId},0,'1',"
            + "#{error},#{nextTime},#{sheetId} FROM DUAL "
            + "WHERE EXISTS (SELECT 1 FROM PERF_CYCLE WHERE ID=#{cycleId} AND STATE='1' AND CSTATE<'5' "
            + "AND ARCHSTATE='0') "
            + "ON DUPLICATE KEY UPDATE LASTERROR=#{error},NEXTRETRYTIME=#{nextTime},ETIME=#{now}")
    int upsertEnqueue(@Param("id") String id, @Param("sheetId") String sheetId,
                      @Param("cycleId") String cycleId, @Param("error") String error,
                      @Param("nextTime") String nextTime, @Param("now") String now);

    /** 到期待重试行：待重试态、活跃标记在位、时刻已到，批 50 */
    @Select("SELECT R.* FROM PERF_RECALC_RETRY R JOIN PERF_CYCLE C ON C.ID=R.CYCLEID AND C.ARCHSTATE='0' "
            + "WHERE R.STATE = '1' AND R.RSTATUS = '1' "
            + "AND R.ACTIVEGUARD IS NOT NULL AND R.NEXTRETRYTIME <= #{now14} "
            + "ORDER BY R.NEXTRETRYTIME LIMIT 50")
    List<PerfRecalcRetry> findDue(@Param("now14") String now14);

    /** 按主键取行（重试后判成败：成功路径已物理删行，查不到=成功）。不可命名 findById——与 SuperMapper 语句 id 冲突 */
    @Select("SELECT * FROM PERF_RECALC_RETRY WHERE ID = #{id} AND STATE = '1'")
    PerfRecalcRetry findRetryById(@Param("id") String id);

    /** 一次重试失败：次数+1、刷新错误与下次时刻 */
    @Update("UPDATE PERF_RECALC_RETRY R INNER JOIN PERF_CYCLE C ON C.ID=R.CYCLEID AND C.CSTATE<'5' "
            + "SET R.RETRYCOUNT=R.RETRYCOUNT+1,R.LASTERROR=#{error},"
            + "R.NEXTRETRYTIME=#{nextTime},R.ETIME=#{now} WHERE R.ID=#{id} AND R.STATE='1'")
    int incrementFailure(@Param("id") String id, @Param("error") String error,
                         @Param("nextTime") String nextTime, @Param("now") String now);

    /** 5 次耗尽转待人工：置 RSTATUS=2 并释放 ACTIVEGUARD（uk 让位给同表未来新活跃行） */
    @Update("UPDATE PERF_RECALC_RETRY R INNER JOIN PERF_CYCLE C ON C.ID=R.CYCLEID AND C.CSTATE<'5' "
            + "SET R.RSTATUS='2',R.ACTIVEGUARD=NULL,R.ETIME=#{now} WHERE R.ID=#{id} AND R.STATE='1'")
    int markManual(@Param("id") String id, @Param("now") String now);

    /** 重算成功清队：只清活跃行，待人工历史行不触碰 */
    @Delete("DELETE R FROM PERF_RECALC_RETRY R JOIN PERF_CYCLE C ON C.ID=R.CYCLEID AND C.ARCHSTATE='0' "
            + "WHERE R.SHEETID=#{sheetId} AND R.ACTIVEGUARD IS NOT NULL")
    int deleteActiveBySheet(@Param("sheetId") String sheetId);

    /** 周期强停/删除收口：物理清该周期全部活跃重试行 */
    @Delete("DELETE FROM PERF_RECALC_RETRY WHERE CYCLEID=#{cycleId} AND ACTIVEGUARD IS NOT NULL")
    int deleteActiveByCycle(@Param("cycleId") String cycleId);

    /** P5 评价收口：待重试和待人工均未终结，必须为 0 */
    @Select("SELECT COUNT(1) FROM PERF_RECALC_RETRY WHERE CYCLEID=#{cycleId} AND STATE='1' AND RSTATUS IN ('1','2')")
    int countUnfinishedByCycle(@Param("cycleId") String cycleId);

    /** 物理删除周期专用：连待人工历史也清零；强停不得调用 */
    @Delete("DELETE FROM PERF_RECALC_RETRY WHERE CYCLEID=#{cycleId}")
    int deleteAllByCycle(@Param("cycleId") String cycleId);
}
