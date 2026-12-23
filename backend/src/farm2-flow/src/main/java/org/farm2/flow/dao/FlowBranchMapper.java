package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowBranchToken;

import java.util.List;

/**
 * FlowBranchToken（插入走 SuperDao；到达/护栏/游标走下列条件 SQL）。
 *
 * <p>到达三段式（同一 FINISH 事务）：lockJoinTokens（FOR UPDATE 锁该 join 全部令牌，
 * 索引同序获取；锁定读结果=最新版本）→ arrive（0→1；**0 行必须由调用方抛异常回滚**，
 * 严禁当幂等吞掉——否则停止作废后会误判最后到达者）→ 从锁集 Java 侧计数
 * （v0.10.1：普通 COUNT 在 RR 下读旧快照会致对称对撞无人续跑），==0 者入队 JOIN 作业。
 *
 * @author SPL
 */
@Mapper
public interface FlowBranchMapper extends SuperMapper<FlowBranchToken> {

    /**
     * 锁定该 join 的全部令牌行（到达三段式第一步）。
     * 调用方必须校验行数==本轮支路数且无 STATE='9' 行，不满足抛异常回滚整个 FINISH。
     */
    @Select("SELECT * FROM ${tableName} WHERE INSTANCEID=#{instanceid} AND JOINNODEID=#{joinnodeid} "
            + "ORDER BY EDGEID ASC FOR UPDATE")
    List<FlowBranchToken> lockJoinTokens(@Param("tableName") String tableName,
                                         @Param("instanceid") String instanceid,
                                         @Param("joinnodeid") String joinnodeid);

    /**
     * 到达：0→1。返回 1=本次置位；返回 0=令牌已到达/已作废/不存在——
     * 正常路径不可达（崩溃重放已提交的到达则作业早已 done），调用方必须抛异常回滚。
     */
    @Update("UPDATE ${tableName} SET STATE='1', ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='0'")
    int arrive(@Param("tableName") String tableName,
               @Param("id") String id,
               @Param("now") String now,
               @Param("euserkey") String euserkey);

    /**
     * 支路办理护栏（替代实例级 casTouchForComplete 的支路版）：
     * 令牌存活且支路游标仍停驻该节点才命中（行锁持至事务提交）。
     * 串行化同支路 or-sign 双办竞态——第二人获锁后任务行 CAS 必 0 行拒绝。
     * 顺序不变式：guard 必须先于任务行 CAS 执行。
     */
    @Update("UPDATE ${tableName} SET ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE INSTANCEID=#{instanceid} AND EDGEID=#{edgeid} AND STATE='0' "
            + "AND CURRENTNODEID=#{nodeid}")
    int casTouchBranch(@Param("tableName") String tableName,
                       @Param("instanceid") String instanceid,
                       @Param("edgeid") String edgeid,
                       @Param("nodeid") String nodeid,
                       @Param("now") String now,
                       @Param("euserkey") String euserkey);

    /**
     * 支路游标推进（支路 enterNode）：幂等 UPDATE，崩溃重放安全。
     * 仅 STATE='0' 时生效（已到达/作废的支路不再移动游标）。
     */
    @Update("UPDATE ${tableName} SET CURRENTNODEID=#{nodeid}, ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE INSTANCEID=#{instanceid} AND EDGEID=#{edgeid} AND STATE='0'")
    int updateCurrentNode(@Param("tableName") String tableName,
                          @Param("instanceid") String instanceid,
                          @Param("edgeid") String edgeid,
                          @Param("nodeid") String nodeid,
                          @Param("now") String now,
                          @Param("euserkey") String euserkey);

    /**
     * 管理员停止实例：该实例全部进行中令牌 0→9（停止锁序中先于任务作废执行）。
     */
    @Update("UPDATE ${tableName} SET STATE='9', ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE INSTANCEID=#{instanceid} AND STATE='0'")
    int voidByInstance(@Param("tableName") String tableName,
                       @Param("instanceid") String instanceid,
                       @Param("now") String now,
                       @Param("euserkey") String euserkey);

    /** 实例全部进行中令牌（并行状态透出/徽标装饰用） */
    @Select("SELECT * FROM ${tableName} WHERE INSTANCEID=#{instanceid} AND STATE='0' "
            + "ORDER BY CTIME ASC, EDGEID ASC")
    List<FlowBranchToken> findActiveByInstance(@Param("tableName") String tableName,
                                               @Param("instanceid") String instanceid);

    /** 批量取一批实例的进行中令牌（列表"并行中×N"装饰用） */
    @Select("<script>SELECT * FROM ${tableName} WHERE STATE='0' AND INSTANCEID IN "
            + "<foreach collection='instanceids' item='iid' open='(' separator=',' close=')'>#{iid}</foreach> "
            + "ORDER BY CTIME ASC</script>")
    List<FlowBranchToken> findActiveByInstances(@Param("tableName") String tableName,
                                                @Param("instanceids") List<String> instanceids);

    /** 按支路边定位进行中令牌（办理/到期护栏定位、TESTACTION 反查支路身份用） */
    @Select("SELECT * FROM ${tableName} WHERE INSTANCEID=#{instanceid} AND EDGEID=#{edgeid} "
            + "AND STATE='0' LIMIT 1")
    FlowBranchToken findActiveByEdge(@Param("tableName") String tableName,
                                     @Param("instanceid") String instanceid,
                                     @Param("edgeid") String edgeid);

    /** 按支路游标定位进行中令牌（试运行决策反查：nodeid → 支路身份；支路互斥保证唯一） */
    @Select("SELECT * FROM ${tableName} WHERE INSTANCEID=#{instanceid} AND CURRENTNODEID=#{nodeid} "
            + "AND STATE='0' LIMIT 1")
    FlowBranchToken findActiveByNode(@Param("tableName") String tableName,
                                     @Param("instanceid") String instanceid,
                                     @Param("nodeid") String nodeid);
}
