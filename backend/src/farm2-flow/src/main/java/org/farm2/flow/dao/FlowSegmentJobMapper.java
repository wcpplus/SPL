package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowSegmentJob;

import java.util.List;

/**
 * FlowSegmentJob（插入走 SuperDao；状态流转走下列条件 UPDATE，全部以行条件保证认领互斥）。
 *
 * @author SPL
 */
@Mapper
public interface FlowSegmentJobMapper extends SuperMapper<FlowSegmentJob> {

    /**
     * 认领待执行作业（at-least-once）：0→1 并登记 worker 凭证与租约。
     * 仅当 STATE=0 且到达可执行时刻命中（返回 1）；重复/并发投递其余线程返回 0 退出。
     */
    @Update("UPDATE ${tableName} SET STATE='1', WORKERTOKEN=#{token}, LEASEEXPIRETIME=#{lease}, "
            + "ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='0' AND (NEXTRUNTIME IS NULL OR NEXTRUNTIME <= #{now})")
    int claim(@Param("tableName") String tableName,
              @Param("id") String id,
              @Param("now") String now,
              @Param("token") String token,
              @Param("lease") String lease,
              @Param("euserkey") String euserkey);

    /**
     * ENTER 步：登记"正在执行的节点/进入连线/步号"并续租。
     * 仅持凭证且 STATE=1 命中（返回 1）；失租 worker（被回收）返回 0，调用方抛 StaleLeaseException。
     */
    @Update("UPDATE ${tableName} SET ATTEMPTNODE=#{attemptnode}, "
            + "ATTEMPTEDGE=#{attemptedge,jdbcType=VARCHAR}, STEPNO=#{stepno}, "
            + "LEASEEXPIRETIME=#{lease}, ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='1' AND WORKERTOKEN=#{token}")
    int enterStep(@Param("tableName") String tableName,
                  @Param("id") String id,
                  @Param("now") String now,
                  @Param("euserkey") String euserkey,
                  @Param("token") String token,
                  @Param("attemptnode") String attemptnode,
                  @Param("attemptedge") String attemptedge,
                  @Param("stepno") int stepno,
                  @Param("lease") String lease);

    /**
     * FINISH 步：节点已完成，清空 ATTEMPT*，登记待下一轮消费的短路/失败边（NONE=正常）。
     * 同样仅持凭证命中；0 行 ⇒ StaleLeaseException（FINISH 整体回滚，不产生重复效果）。
     */
    @Update("UPDATE ${tableName} SET ATTEMPTNODE=NULL, ATTEMPTEDGE=NULL, FORWARDEDGE=#{forwardedge}, "
            + "ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='1' AND WORKERTOKEN=#{token}")
    int finishStep(@Param("tableName") String tableName,
                   @Param("id") String id,
                   @Param("now") String now,
                   @Param("euserkey") String euserkey,
                   @Param("token") String token,
                   @Param("forwardedge") String forwardedge);

    /**
     * 段结束（到达人工节点已派单 / END 已办结）：置完成并清空凭证、租约与进度。
     * 与边界的派单/办结在同一 FINISH 事务（0 行 ⇒ 整体回滚，防重复待办/办结）。
     */
    @Update("UPDATE ${tableName} SET STATE='2', ATTEMPTNODE=NULL, ATTEMPTEDGE=NULL, FORWARDEDGE='NONE', "
            + "WORKERTOKEN=NULL, LEASEEXPIRETIME=NULL, ACTIVEGUARD=NULL, ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='1' AND WORKERTOKEN=#{token}")
    int done(@Param("tableName") String tableName,
             @Param("id") String id,
             @Param("now") String now,
             @Param("euserkey") String euserkey,
             @Param("token") String token);

    /**
     * 作业失败（业务确定性错误 / 重试超限 / 回收超限）：置 3 并清空凭证、租约、进度与失败原因。
     */
    @Update("UPDATE ${tableName} SET STATE='3', ATTEMPTNODE=NULL, ATTEMPTEDGE=NULL, FORWARDEDGE='NONE', "
            + "WORKERTOKEN=NULL, LEASEEXPIRETIME=NULL, ACTIVEGUARD=NULL, LASTFAILREASON=#{reason,jdbcType=VARCHAR}, "
            + "ETIME=#{now}, EUSERKEY=#{euserkey} WHERE ID=#{id}")
    int markFailed(@Param("tableName") String tableName,
                   @Param("id") String id,
                   @Param("now") String now,
                   @Param("euserkey") String euserkey,
                   @Param("reason") String reason);

    /**
     * 系统性异常：重排队等退避后重放。保留 ATTEMPT 与 STEPNO（崩溃锚点），仅回 0、清凭证、登重试次数。
     * 仅持凭证命中（0 行说明作业已被回收/处置，worker 静默退出）。
     */
    @Update("UPDATE ${tableName} SET STATE='0', WORKERTOKEN=NULL, LEASEEXPIRETIME=NULL, "
            + "NEXTRUNTIME=#{nextruntime}, RETRYCOUNT=#{retrycount}, LASTFAILREASON=#{reason}, "
            + "ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='1' AND WORKERTOKEN=#{token}")
    int requeue(@Param("tableName") String tableName,
                @Param("id") String id,
                @Param("now") String now,
                @Param("euserkey") String euserkey,
                @Param("token") String token,
                @Param("nextruntime") String nextruntime,
                @Param("retrycount") int retrycount,
                @Param("reason") String reason);

    /**
     * 扫描器回收超时租约：1→0、清凭证、立即可重新认领，回收次数 +1（不计入重试）。
     * 仅当 STATE=1 且租约确实过期命中（返回 1）。
     */
    @Update("UPDATE ${tableName} SET STATE='0', WORKERTOKEN=NULL, LEASEEXPIRETIME=NULL, "
            + "NEXTRUNTIME=#{now}, RECLAIMCOUNT=#{reclaimcount}, ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='1' AND LEASEEXPIRETIME < #{now}")
    int reclaimLease(@Param("tableName") String tableName,
                     @Param("id") String id,
                     @Param("now") String now,
                     @Param("euserkey") String euserkey,
                     @Param("reclaimcount") int reclaimcount);

    /**
     * 认领阶段失败（claim UPDATE 本身抛异常，作业仍 STATE=0）：记录原因/次数并退避（STATE 保持 0）。
     * 仅当 STATE=0 命中（返回 1）；不静默吞错，前台据此显示"等待重试"。
     */
    @Update("UPDATE ${tableName} SET WORKERTOKEN=NULL, LEASEEXPIRETIME=NULL, "
            + "NEXTRUNTIME=#{nextruntime}, RETRYCOUNT=#{retrycount}, LASTFAILREASON=#{reason}, "
            + "ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='0'")
    int noteClaimFailure(@Param("tableName") String tableName,
                         @Param("id") String id,
                         @Param("now") String now,
                         @Param("euserkey") String euserkey,
                         @Param("nextruntime") String nextruntime,
                         @Param("retrycount") int retrycount,
                         @Param("reason") String reason);

    /** 扫描器：到期待执行作业（STATE=0 且到达可执行时刻），按入队先后取一批 */
    @Select("SELECT * FROM ${tableName} WHERE STATE='0' "
            + "AND (NEXTRUNTIME IS NULL OR NEXTRUNTIME <= #{now}) "
            + "ORDER BY CTIME ASC LIMIT #{limit}")
    List<FlowSegmentJob> findDue(@Param("tableName") String tableName,
                                 @Param("now") String now,
                                 @Param("limit") int limit);

    /** 扫描器：租约超时的执行中作业，按租约到期先后取一批 */
    @Select("SELECT * FROM ${tableName} WHERE STATE='1' AND LEASEEXPIRETIME < #{now} "
            + "ORDER BY LEASEEXPIRETIME ASC LIMIT #{limit}")
    List<FlowSegmentJob> findStale(@Param("tableName") String tableName,
                                   @Param("now") String now,
                                   @Param("limit") int limit);

    /**
     * 实例某支路的活跃作业（STATE 0/1；定时认领第 4 步不变量检查的支路版）；无则空列表。
     */
    @Select("SELECT * FROM ${tableName} WHERE INSTANCEID=#{instanceid} "
            + "AND BRANCHEDGE=#{branchedge} AND STATE IN ('0','1') ORDER BY CTIME ASC")
    List<FlowSegmentJob> findActiveByInstanceAndBranch(@Param("tableName") String tableName,
                                                       @Param("instanceid") String instanceid,
                                                       @Param("branchedge") String branchedge);

    /** 实例活跃作业（STATE 0/1）计数；v0.10.0 processing 新口径（多支路并存） */
    @Select("SELECT COUNT(*) FROM ${tableName} WHERE INSTANCEID=#{instanceid} AND STATE IN ('0','1')")
    int countActiveByInstance(@Param("tableName") String tableName,
                              @Param("instanceid") String instanceid);

    /**
     * 实例全部活跃作业批量失败（停止实例用）：仅命中 STATE 0/1，
     * 已完成(2)/失败(3)不动（补现状"markFailed 无状态条件会改 done"的缺陷）；返回置失败行数。
     */
    @Update("UPDATE ${tableName} SET STATE='3', WORKERTOKEN=NULL, LEASEEXPIRETIME=NULL, ACTIVEGUARD=NULL, "
            + "LASTFAILREASON=#{reason}, ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE INSTANCEID=#{instanceid} AND STATE IN ('0','1')")
    int markFailedByInstance(@Param("tableName") String tableName,
                             @Param("instanceid") String instanceid,
                             @Param("reason") String reason,
                             @Param("now") String now,
                             @Param("euserkey") String euserkey);

    /** 实例最近一条作业（test/status 派生处理中态），无则返回 null */
    @Select("SELECT * FROM ${tableName} WHERE INSTANCEID=#{instanceid} "
            + "ORDER BY CTIME DESC LIMIT 1")
    FlowSegmentJob findLatestByInstance(@Param("tableName") String tableName,
                                        @Param("instanceid") String instanceid);
}
