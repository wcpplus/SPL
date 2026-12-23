package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrContractRemind;

/**
 * 合同到期提醒队列
 *
 * @author farm2-hr
 */
@Mapper
public interface HrContractRemindMapper extends SuperMapper<HrContractRemind> {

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
     * 取消待发：0→9（合同解除/删除时；已发行不撤回）。
     */
    @Update("UPDATE ${tableName} SET STATE='9', ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE CONTRACTID=#{contractid} AND STATE='0'")
    int cancelPending(@Param("tableName") String tableName,
                      @Param("contractid") String contractid,
                      @Param("etime") String etime,
                      @Param("euserkey") String euserkey);

    /**
     * 复活已取消：9→0（解除撤销——CTTERMINATE 从有值改回 NONE；已发行 STATE=1 不动）。
     */
    @Update("UPDATE ${tableName} SET STATE='0', ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE CONTRACTID=#{contractid} AND STATE='9'")
    int reviveCancelled(@Param("tableName") String tableName,
                        @Param("contractid") String contractid,
                        @Param("etime") String etime,
                        @Param("euserkey") String euserkey);

    /**
     * 按 (CONTRACTID, TIER) 锚查行（任何状态：0/1/9 均算占位——已提醒/已取消不重插）；无行返回 null。
     */
    @Select("SELECT * FROM ${tableName} WHERE CONTRACTID=#{contractid} AND TIER=#{tier} LIMIT 1")
    org.farm2.hr.domain.HrContractRemind findByContractAndTier(@Param("tableName") String tableName,
                                                               @Param("contractid") String contractid,
                                                               @Param("tier") String tier);
}
