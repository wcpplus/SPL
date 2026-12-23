package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowTimer;

import java.util.List;

/**
 * FlowTimer（插入走 SuperDao；状态流转走下列条件 UPDATE，全部以行条件保证认领互斥）。
 *
 * @author SPL
 */
@Mapper
public interface FlowTimerMapper extends SuperMapper<FlowTimer> {

    /**
     * 到期认领：0→1。多服务器/多扫描器并发只一行命中（返回 1），其余返回 0。
     */
    @Update("UPDATE ${tableName} SET STATE='1', ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='0'")
    int claim(@Param("tableName") String tableName,
              @Param("id") String id,
              @Param("now") String now,
              @Param("euserkey") String euserkey);

    /**
     * 防御性释放认领：1→0（"存在活动段作业"不变量被违反时下轮再试）。
     */
    @Update("UPDATE ${tableName} SET STATE='0', ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='1'")
    int releaseClaim(@Param("tableName") String tableName,
                     @Param("id") String id,
                     @Param("now") String now,
                     @Param("euserkey") String euserkey);

    /**
     * 单条取消：1→9（认领后实例护栏失败：实例已停/游标已离开）。
     */
    @Update("UPDATE ${tableName} SET STATE='9', ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='1'")
    int cancel(@Param("tableName") String tableName,
               @Param("id") String id,
               @Param("now") String now,
               @Param("euserkey") String euserkey);

    /**
     * 管理员停止实例：该实例全部待触发行 0→9。
     */
    @Update("UPDATE ${tableName} SET STATE='9', ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE INSTANCEID=#{instanceid} AND STATE='0'")
    int cancelByInstance(@Param("tableName") String tableName,
                         @Param("instanceid") String instanceid,
                         @Param("now") String now,
                         @Param("euserkey") String euserkey);

    /**
     * 到期扫描：STATE=0 且触发时间已到，按实例 DEBUG 标记过滤（debug=1 试运行/0 正式），
     * 按触发先后取一批。JOIN 实例行（命中 idx_flow_timer_scan；实例不存在的孤儿 timer 不扫）。
     */
    @Select("SELECT t.* FROM ${tableName} t JOIN FLOW_INSTANCE i ON t.INSTANCEID=i.ID "
            + "WHERE t.STATE='0' AND t.TRIGERTIME <= #{now} AND i.DEBUG=#{debug} "
            + "ORDER BY t.TRIGERTIME ASC LIMIT #{limit}")
    List<FlowTimer> findDue(@Param("tableName") String tableName,
                            @Param("now") String now,
                            @Param("limit") int limit,
                            @Param("debug") String debug);

    /**
     * 实例当前待触发行（最新一条 STATE=0；试运行状态透出用），无则 null。
     */
    @Select("SELECT * FROM ${tableName} WHERE INSTANCEID=#{instanceid} AND STATE='0' "
            + "ORDER BY CTIME DESC LIMIT 1")
    FlowTimer findActiveByInstance(@Param("tableName") String tableName,
                                   @Param("instanceid") String instanceid);

    /**
     * 实例全部待触发（STATE=0）定时行（v0.10.0 多支路 awaitingTimers 用）。
     */
    @Select("SELECT * FROM ${tableName} WHERE INSTANCEID=#{instanceid} AND STATE='0' ORDER BY TRIGERTIME ASC")
    List<FlowTimer> findActiveListByInstance(@Param("tableName") String tableName,
                                             @Param("instanceid") String instanceid);

    /**
     * 批量取一批实例的当前待触发行（列表"定时等待中"装饰用）；CTIME 倒序，调用方按实例取首条。
     */
    @Select("<script>SELECT * FROM ${tableName} WHERE STATE='0' AND INSTANCEID IN "
            + "<foreach collection='instanceids' item='iid' open='(' separator=',' close=')'>#{iid}</foreach> "
            + "ORDER BY CTIME DESC</script>")
    List<FlowTimer> findActiveByInstances(@Param("tableName") String tableName,
                                          @Param("instanceids") List<String> instanceids);
}
