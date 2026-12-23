package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrCheckinRecord;

/**
 * hr_checkin_record 表 MyBatis Mapper
 *
 * @author farm2-hr
 */
@Mapper
public interface HrCheckinRecordMapper extends SuperMapper<HrCheckinRecord> {

    /**
     * 按天级幂等键查唯一记录
     * <p>
     * 幂等键 = (SOURCE, EXUSERID, WORKDATE)：一人一天一条。
     * 企微打卡接口不返回记录 ID、补卡/改卡会改写原记录，且多班次会把同一天的多次打卡
     * 拆成多条流水，故只能按 (人,日) 定位。
     *
     * @param tableName 表名
     * @param source    来源渠道
     * @param exuserid  第三方用户ID
     * @param workdate  归属日期 yyyyMMdd
     * @return 记录，无则返回 null
     */
    @Select("SELECT * FROM ${tableName} WHERE SOURCE = #{source} AND EXUSERID = #{exuserid} "
            + "AND WORKDATE = #{workdate}")
    HrCheckinRecord findByDayKey(@Param("tableName") String tableName,
                                 @Param("source") String source,
                                 @Param("exuserid") String exuserid,
                                 @Param("workdate") String workdate);
}
