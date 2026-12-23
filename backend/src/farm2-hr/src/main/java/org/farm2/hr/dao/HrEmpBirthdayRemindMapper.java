package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrEmpBirthdayRemind;

/**
 * 员工生日提醒队列
 *
 * @author farm2-hr
 */
@Mapper
public interface HrEmpBirthdayRemindMapper extends SuperMapper<HrEmpBirthdayRemind> {

    /**
     * 认领：0→1 条件 UPDATE（多服务器互斥，0 行=他人已认领）。
     */
    @Update("UPDATE ${tableName} SET STATE='1', ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='0'")
    int claim(@Param("tableName") String tableName,
              @Param("id") String id,
              @Param("etime") String etime,
              @Param("euserkey") String euserkey);

    /**
     * 按 (USERKEY, YEAR, TIER) 锚查行（任何状态均算占位——同年同档只提醒一次）；无行返回 null。
     */
    @Select("SELECT * FROM ${tableName} WHERE USERKEY=#{userkey} AND YEAR=#{year} AND TIER=#{tier} LIMIT 1")
    HrEmpBirthdayRemind findByUserYearTier(@Param("tableName") String tableName,
                                           @Param("userkey") String userkey,
                                           @Param("year") String year,
                                           @Param("tier") String tier);
}
