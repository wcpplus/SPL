package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfRrun;

import java.util.List;

/**
 * 结果规则执行记录自定义 SQL（P5-R4b/R4c）。
 * 通用 insert/findById/update 走 SuperMapper + SuperDao 反射通道；本接口放幂等查询、级联删除与
 * R4c 状态机条件翻转。方法名禁止与 SuperMapper 继承方法同名（statement id 不含参数签名，同名仅真机启动暴露）。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfRrunMapper extends SuperMapper<PerfRrun> {

    /**
     * 按幂等键查执行记录（发布重入先查后插用）；uk_perf_rrun_exec 保证至多一条。
     */
    @Select("SELECT * FROM PERF_RRUN WHERE EXECKEY = #{execKey} LIMIT 1")
    PerfRrun findByExecKey(@Param("execKey") String execKey);

    /**
     * 删周期级联：按周期物理清空全部执行记录（不带 STATE 谓词，兼防历史脏行漏网）。
     */
    @Delete("DELETE FROM PERF_RRUN WHERE CYCLEID = #{cycleId}")
    int deleteByCycleId(@Param("cycleId") String cycleId);

    /** 周期内全部待发射（RSTATE=0）记录，发布 afterCommit 派发用。 */
    @Select("SELECT R.* FROM PERF_RRUN R JOIN PERF_CYCLE C ON C.ID=R.CYCLEID AND C.ARCHSTATE='0' "
            + "WHERE R.CYCLEID = #{cycleId} AND R.RSTATE = '0' ORDER BY R.CTIME, R.ID")
    List<PerfRrun> listPendingByCycle(@Param("cycleId") String cycleId);

    /**
     * 巡检候选①：待发射超宽限期仍未认领（RSTATE=0 且 CTIME 早于截止时刻）。
     * 14 位时间戳字典序即时间序，cutoff 为服务端算好的 yyyyMMddHHmmss。
     */
    @Select("SELECT R.* FROM PERF_RRUN R JOIN PERF_CYCLE C ON C.ID=R.CYCLEID AND C.ARCHSTATE='0' "
            + "WHERE R.RSTATE = '0' AND R.CTIME < #{cutoff} ORDER BY R.CTIME LIMIT #{limit}")
    List<PerfRrun> listStalePending(@Param("cutoff") String cutoff, @Param("limit") int limit);

    /** 巡检候选②：已认领超宽限期仍未回写（RSTATE=1 且 CLAIMTIME 早于截止时刻，典型为认领后进程崩溃）。 */
    @Select("SELECT R.* FROM PERF_RRUN R JOIN PERF_CYCLE C ON C.ID=R.CYCLEID AND C.ARCHSTATE='0' "
            + "WHERE R.RSTATE = '1' AND R.CLAIMTIME < #{cutoff} ORDER BY R.CLAIMTIME LIMIT #{limit}")
    List<PerfRrun> listStaleClaimed(@Param("cutoff") String cutoff, @Param("limit") int limit);

    /**
     * 自动派发条件认领：0→1，期望态谓词保证多实例并发只一个成功，返 0=被抢/状态已变，调用方跳过。
     * ATTEMPTS 同事务 +1，CLAIMTIME 记录认领时刻（巡检 1 态宽限从该时刻起算）。
     */
    @Update("UPDATE PERF_RRUN R JOIN PERF_CYCLE C ON C.ID=R.CYCLEID AND C.ARCHSTATE='0' "
            + "SET R.RSTATE='1', R.CLAIMTIME=#{now}, R.ATTEMPTS=R.ATTEMPTS+1, R.ETIME=#{now} "
            + "WHERE R.ID=#{id} AND R.RSTATE='0'")
    int claimPending(@Param("id") String id, @Param("now") String now);

    /**
     * 手工重试条件认领：3→1（仅待人工记录可重试），返 0=状态已变/非待人工，调用方拒绝。
     */
    @Update("UPDATE PERF_RRUN R JOIN PERF_CYCLE C ON C.ID=R.CYCLEID AND C.ARCHSTATE='0' "
            + "SET R.RSTATE='1', R.CLAIMTIME=#{now}, R.ATTEMPTS=R.ATTEMPTS+1, R.ETIME=#{now} "
            + "WHERE R.ID=#{id} AND R.RSTATE='3'")
    int claimForRetry(@Param("id") String id, @Param("now") String now);

    /** 成功回写：1→2 已发射，记 EMITTIME 并清空历史错误。 */
    @Update("UPDATE PERF_RRUN R JOIN PERF_CYCLE C ON C.ID=R.CYCLEID AND C.ARCHSTATE='0' "
            + "SET R.RSTATE='2', R.EMITTIME=#{now}, R.ETIME=#{now}, R.LASTERROR=NULL "
            + "WHERE R.ID=#{id} AND R.RSTATE='1'")
    int markEmitted(@Param("id") String id, @Param("now") String now);

    /** 失败/超时转人工：置 RSTATE=3 并写截断后的错误摘要（LASTERROR varchar1024）。 */
    @Update("UPDATE PERF_RRUN R JOIN PERF_CYCLE C ON C.ID=R.CYCLEID AND C.ARCHSTATE='0' "
            + "SET R.RSTATE='3', R.LASTERROR=#{error}, R.ETIME=#{now} WHERE R.ID=#{id}")
    int markManual(@Param("id") String id, @Param("now") String now, @Param("error") String error);
}
