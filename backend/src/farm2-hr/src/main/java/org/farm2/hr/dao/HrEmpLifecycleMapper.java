package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrEmpLifecycle;

import java.util.List;
import java.util.Map;

/**
 * 员工生命周期
 *
 * @author farm2-hr
 */
@Mapper
public interface HrEmpLifecycleMapper extends SuperMapper<HrEmpLifecycle> {

    /**
     * 全员有效入职事件日期（EVENT=1 + STATE=1；correct 保证每人至多一条）。
     * 员工管理 ENTRYDATE 富化与入职日期区间筛选共用这一份数据，行键 USERKEY/EVENTDATE（大写）。
     */
    @Select("SELECT USERKEY, EVENTDATE FROM ${tableName} WHERE STATE='1' AND EVENT='1'")
    List<Map<String, Object>> findActiveOnboardDates(@Param("tableName") String tableName);

    /**
     * 区间内有效生命周期事件按事件类型计数（门户"本月人事变动"入职/转正/离职用）：
     * 行键 EVENT/CNT；只统计 EVENT 1/2/3/4，EVENTDATE 落 [from, to] 闭区间（yyyyMMdd）。
     * 离职=EVENT 3+4 由调用方合并；纠错旧行 STATE='0' 天然排除。
     */
    @Select("SELECT EVENT, COUNT(*) AS CNT FROM ${tableName} "
            + "WHERE STATE='1' AND EVENT IN ('1','2','3','4') "
            + "AND EVENTDATE >= #{from} AND EVENTDATE <= #{to} GROUP BY EVENT")
    List<Map<String, Object>> countEventsByRange(@Param("tableName") String tableName,
                                                 @Param("from") String from,
                                                 @Param("to") String to);

    /**
     * 区间内按月（EVENTDATE 前 6 位 yyyyMM）统计入职/离职事件数（门户近 6 月趋势用）：
     * 行键 MON/ENTRY_CNT/LEAVE_CNT；无事件的月份不返回，缺月由服务层补 0。
     */
    @Select("SELECT SUBSTR(EVENTDATE,1,6) AS MON, "
            + "SUM(CASE WHEN EVENT='1' THEN 1 ELSE 0 END) AS ENTRY_CNT, "
            + "SUM(CASE WHEN EVENT IN ('3','4') THEN 1 ELSE 0 END) AS LEAVE_CNT "
            + "FROM ${tableName} WHERE STATE='1' AND EVENT IN ('1','3','4') "
            + "AND EVENTDATE >= #{from} AND EVENTDATE <= #{to} "
            + "GROUP BY SUBSTR(EVENTDATE,1,6)")
    List<Map<String, Object>> monthlyEntryLeave(@Param("tableName") String tableName,
                                                @Param("from") String from,
                                                @Param("to") String to);

    /**
     * 区间内发生过指定事件（STATE='1'）的去重员工集合（门户"离职当月"节点与
     * roster 本月入/离职预置用）；EVENTDATE 闭区间 [from, to]。
     * 注意 events 不做白名单校验（已 #{} 参数化无注入面），仅限调用方传受控内部码
     * （"1"/"2"/"3"/"4"），禁止透传外部入参。
     */
    @Select("<script>SELECT DISTINCT USERKEY FROM ${tableName} "
            + "WHERE STATE='1' AND EVENTDATE &gt;= #{from} AND EVENTDATE &lt;= #{to} "
            + "AND EVENT IN "
            + "<foreach collection='events' item='ev' open='(' separator=',' close=')'>#{ev}</foreach>"
            + "</script>")
    List<String> findActiveUserKeysByEventRange(@Param("tableName") String tableName,
                                                @Param("from") String from,
                                                @Param("to") String to,
                                                @Param("events") java.util.Collection<String> events);
}
