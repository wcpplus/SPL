package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowTaskWarn;

import java.util.List;

/**
 * FlowTaskWarn（插入走 SuperDao；状态流转走下列条件 UPDATE，全部以行条件保证认领互斥）。
 *
 * @author SPL
 */
@Mapper
public interface FlowTaskWarnMapper extends SuperMapper<FlowTaskWarn> {

    /**
     * 到点认领：0→1（已发）。多服务器/多扫描器并发只一行命中（返回 1），其余返回 0。
     */
    @Update("UPDATE ${tableName} SET STATE='1', ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='0'")
    int claim(@Param("tableName") String tableName,
              @Param("id") String id,
              @Param("now") String now,
              @Param("euserkey") String euserkey);

    /**
     * 认领后护栏失败：1→9（任务已办/实例已停/已终止，提醒无意义）。
     */
    @Update("UPDATE ${tableName} SET STATE='9', ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='1'")
    int cancelClaimed(@Param("tableName") String tableName,
                      @Param("id") String id,
                      @Param("now") String now,
                      @Param("euserkey") String euserkey);

    /**
     * 任务终结联动作废：该任务全部待发行 0→9（完成/驳回/转办旧任务——未发即作废，不补发）。
     */
    @Update("UPDATE ${tableName} SET STATE='9', ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE TASKKEY=#{taskkey} AND STATE='0'")
    int cancelPendingByTaskKey(@Param("tableName") String tableName,
                               @Param("taskkey") String taskkey,
                               @Param("now") String now,
                               @Param("euserkey") String euserkey);

    /**
     * 普通完成路径作废：该实例该节点全部待发行 0→9。
     * 完成即出结果 + voidOthers 作废同节点候选，节点上已无在办任务，两拨任务的待发行一并作废。
     */
    @Update("UPDATE ${tableName} w JOIN FLOW_TASK t ON w.TASKKEY=t.ID "
            + "SET w.STATE='9', w.ETIME=#{now}, w.EUSERKEY=#{euserkey} "
            + "WHERE w.STATE='0' AND t.INSTANCEID=#{instanceid} AND t.NODEID=#{nodeid}")
    int cancelPendingByInstanceNode(@Param("tableName") String tableName,
                                    @Param("instanceid") String instanceid,
                                    @Param("nodeid") String nodeid,
                                    @Param("now") String now,
                                    @Param("euserkey") String euserkey);

    /**
     * 实例终止作废：该实例全部待发行 0→9（与 timer cancelByInstance 同位调用）。
     */
    @Update("UPDATE ${tableName} SET STATE='9', ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE INSTANCEID=#{instanceid} AND STATE='0'")
    int cancelPendingByInstance(@Param("tableName") String tableName,
                                @Param("instanceid") String instanceid,
                                @Param("now") String now,
                                @Param("euserkey") String euserkey);

    /**
     * 到期扫描：STATE=0 且触发时刻已到，只捞仍在运行的正式实例任务
     * （JOIN 双护栏：flow_task STATE=1 在办 + flow_instance STATE=1 运行中且 DEBUG='0'；
     * 不满足的行不出现在结果里，由认领事务内护栏兜底置 9）。
     */
    @Select("SELECT w.* FROM ${tableName} w "
            + "JOIN FLOW_TASK t ON w.TASKKEY=t.ID AND t.STATE='1' "
            + "JOIN FLOW_INSTANCE i ON w.INSTANCEID=i.ID AND i.STATE='1' AND i.DEBUG='0' "
            + "WHERE w.STATE='0' AND w.FIRETIME <= #{now} "
            + "ORDER BY w.FIRETIME ASC LIMIT #{limit}")
    List<FlowTaskWarn> findDue(@Param("tableName") String tableName,
                               @Param("now") String now,
                               @Param("limit") int limit);
}
