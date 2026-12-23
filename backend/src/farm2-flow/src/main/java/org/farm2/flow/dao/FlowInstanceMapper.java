package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowRuntimeInstance;

/**
 * FlowRuntimeInstance
 *
 * @author SPL
 */
@Mapper
public interface FlowInstanceMapper extends SuperMapper<FlowRuntimeInstance> {

    /**
     * 办理并发护栏：条件更新抢占。
     * 仅当实例仍运行且停留在该任务节点时命中（返回 1）；
     * 第二个并发办理在行锁释放后重查条件失败（返回 0）。
     */
    @Update("UPDATE ${tableName} SET ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='1' AND CURRENTNODEID=#{nodeid}")
    int casTouch(@Param("tableName") String tableName,
                 @Param("id") String id,
                 @Param("nodeid") String nodeid,
                 @Param("etime") String etime,
                 @Param("euserkey") String euserkey);

    /**
     * 定时触发护栏：条件更新抢占（SQL 同 casTouch，独立命名以语义清晰）。
     * 仅当实例仍运行且游标停留在该 TIMER 节点时命中（返回 1），并持行锁至认领事务提交。
     */
    @Update("UPDATE ${tableName} SET ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='1' AND CURRENTNODEID=#{nodeid}")
    int casTouchForTimer(@Param("tableName") String tableName,
                         @Param("id") String id,
                         @Param("nodeid") String nodeid,
                         @Param("etime") String etime,
                         @Param("euserkey") String euserkey);

    /** 每次办理后按最新上下文重渲染标题（占位在对应节点完成后补全） */
    @Update("UPDATE ${tableName} SET TITLE=#{title}, ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id}")
    int updateTitle(@Param("tableName") String tableName,
                    @Param("id") String id,
                    @Param("title") String title,
                    @Param("etime") String etime,
                    @Param("euserkey") String euserkey);

    /** 进入人工等待节点：更新当前节点 */
    @Update("UPDATE ${tableName} SET CURRENTNODEID=#{nodeid}, ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id}")
    int updateCurrentNode(@Param("tableName") String tableName,
                          @Param("id") String id,
                          @Param("nodeid") String nodeid,
                          @Param("etime") String etime,
                          @Param("euserkey") String euserkey);

    /**
     * 办结：STATE=2、清空当前节点、写办结时间，并固化结果模板渲染文本（RESULTTEXT）。
     */
    @Update("UPDATE ${tableName} SET STATE='2', CURRENTNODEID=NULL, ENDTIME=#{endtime}, "
            + "RESULTTEXT=#{resultText,jdbcType=VARCHAR}, "
            + "ETIME=#{etime}, EUSERKEY=#{euserkey} WHERE ID=#{id}")
    int complete(@Param("tableName") String tableName,
                 @Param("id") String id,
                 @Param("endtime") String endtime,
                 @Param("resultText") String resultText,
                 @Param("etime") String etime,
                 @Param("euserkey") String euserkey);

    /** 置异常：STATE=5、清空当前节点（最后上下文见 ERROR 留痕） */
    @Update("UPDATE ${tableName} SET STATE='5', CURRENTNODEID=NULL, "
            + "ETIME=#{etime}, EUSERKEY=#{euserkey} WHERE ID=#{id}")
    int markError(@Param("tableName") String tableName,
                  @Param("id") String id,
                  @Param("etime") String etime,
                  @Param("euserkey") String euserkey);

    /** 管理员停止：STATE=4 取消、清空当前节点、写结束时间；仅运行中可停（返回 0=状态已变化） */
    @Update("UPDATE ${tableName} SET STATE='4', CURRENTNODEID=NULL, ENDTIME=#{endtime}, "
            + "ETIME=#{etime}, EUSERKEY=#{euserkey} WHERE ID=#{id} AND STATE='1'")
    int cancel(@Param("tableName") String tableName,
               @Param("id") String id,
               @Param("endtime") String endtime,
               @Param("etime") String etime,
               @Param("euserkey") String euserkey);
}
