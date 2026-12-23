package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowMiBatch;

/**
 * FlowMiBatch（插入/删除走 SuperDao；批次锁定/关闭走下列条件 SQL）。
 *
 * <p>收口协议：lockByMikey（FOR UPDATE，办理/追加/转交第一步）→ 调用方按 STATE 分流
 * （open 继续、closed 拒收）→ closeByMikey（收口时 0→1 CAS）。
 *
 * @author SPL
 */
@Mapper
public interface FlowMiBatchMapper extends SuperMapper<FlowMiBatch> {

    /** 按批次键锁定状态行（协议第一步；MIKEY 唯一索引，至多一行） */
    @Select("SELECT * FROM ${tableName} WHERE MIKEY=#{mikey} FOR UPDATE")
    FlowMiBatch lockByMikey(@Param("tableName") String tableName,
                            @Param("mikey") String mikey);

    /** 收口：open→closed。返回 1=本次关闭；0=已关闭/不存在（调用方按并发异常处理） */
    @Update("UPDATE ${tableName} SET STATE='1', ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE MIKEY=#{mikey} AND STATE='0'")
    int closeByMikey(@Param("tableName") String tableName,
                     @Param("mikey") String mikey,
                     @Param("now") String now,
                     @Param("euserkey") String euserkey);

    /** 停止实例：该实例全部 open 批次行关闭（锁序中先于 task 作废） */
    @Update("UPDATE ${tableName} SET STATE='1', ETIME=#{now}, EUSERKEY=#{euserkey} "
            + "WHERE INSTANCEID=#{instanceid} AND STATE='0'")
    int closeByInstance(@Param("tableName") String tableName,
                        @Param("instanceid") String instanceid,
                        @Param("now") String now,
                        @Param("euserkey") String euserkey);
}
