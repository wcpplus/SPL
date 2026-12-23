package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrContract;

/**
 * 劳动合同台账
 *
 * @author farm2-hr
 */
@Mapper
public interface HrContractMapper extends SuperMapper<HrContract> {

    /**
     * 同员工同编号的有效行 id（编号唯一校验；excludeId 非空时排除自身，编辑场景）。
     */
    @Select("SELECT ID FROM ${tableName} "
            + "WHERE USERKEY=#{userkey} AND CTNO=#{ctno} AND STATE='1' "
            + "AND (#{excludeId} IS NULL OR ID <> #{excludeId}) LIMIT 1")
    String findDupId(@Param("tableName") String tableName,
                     @Param("userkey") String userkey,
                     @Param("ctno") String ctno,
                     @Param("excludeId") String excludeId);

    /**
     * 到期提醒候选（扫描器主查询，走 idx_hr_contract_scan；智能体合同到期工具共用）：有效+未解除+有到期日，
     * 到期日落在 (today, day60] 的合同行，join 用户表取员工姓名；LIMIT 批次防大表慢查。
     * ORDER BY CTEND ASC：超取截断时保留最早到期者（M2 加——扫描器对顺序无感，
     * 最早优先对提醒业务无害且更合理；智能体工具依赖此序做视野过滤后的名单截断）。
     */
    @Select("SELECT A.ID AS ID, A.USERKEY AS USERKEY, A.CTNO AS CTNO, A.CTEND AS CTEND, "
            + "B.NAME AS EMPNAME FROM ${tableName} A "
            + "JOIN FARM2_LOCAL_USER B ON A.USERKEY=B.LOGINNAME "
            + "WHERE A.STATE='1' AND A.CTEND<>'NONE' AND A.CTTERMINATE='NONE' "
            + "AND A.CTEND<=#{day60} AND A.CTEND>#{today} ORDER BY A.CTEND ASC LIMIT #{limit}")
    java.util.List<java.util.Map<String, Object>> findExpiringCandidates(
            @Param("tableName") String tableName,
            @Param("today") String today,
            @Param("day60") String day60,
            @Param("limit") int limit);

    /**
     * 按来源键查有效合同行（D10 动作幂等锚：SRCKEY='FLW:实例ID'，按实例全表查——一个实例只建一行）；无行返回 null。
     */
    @Select("SELECT * FROM ${tableName} WHERE STATE='1' AND SRCKEY=#{srckey} LIMIT 1")
    HrContract findBySrckey(@Param("tableName") String tableName,
                            @Param("srckey") String srckey);

    /**
     * 30 天到期聚合（门户 KPI，按涉及人数去重 + 窗口内最早到期日同一趟）：
     * 有效+未解除+有到期日，CTEND 落 (today, day30]（今天到期归"已到期"档不计），
     * 员工限定在门户传入的在职状态集合内。行键 CNT/NEAREST；调用方须保证集合非空。
     */
    @Select("<script>SELECT COUNT(DISTINCT A.USERKEY) AS CNT, MIN(A.CTEND) AS NEAREST "
            + "FROM ${tableName} A WHERE A.STATE='1' AND A.CTTERMINATE='NONE' AND A.CTEND&lt;&gt;'NONE' "
            + "AND A.CTEND>#{today} AND A.CTEND&lt;=#{day30} AND A.USERKEY IN "
            + "<foreach collection='userkeys' item='k' open='(' separator=',' close=')'>#{k}</foreach></script>")
    java.util.Map<String, Object> countExpiring30d(@Param("tableName") String tableName,
                                                   @Param("today") String today,
                                                   @Param("day30") String day30,
                                                   @Param("userkeys") java.util.Collection<String> userkeys);

    /**
     * 60 天到期合同份数（门户"今日 HR 待办"合同组，档位 2+3 按份不按人）：
     * 口径同 30 天，窗口 (today, day60]；一人多份合同各计 1。调用方须保证集合非空。
     */
    @Select("<script>SELECT COUNT(*) FROM ${tableName} A "
            + "WHERE A.STATE='1' AND A.CTTERMINATE='NONE' AND A.CTEND&lt;&gt;'NONE' "
            + "AND A.CTEND>#{today} AND A.CTEND&lt;=#{day60} AND A.USERKEY IN "
            + "<foreach collection='userkeys' item='k' open='(' separator=',' close=')'>#{k}</foreach></script>")
    int countExpiring60dByContract(@Param("tableName") String tableName,
                                   @Param("today") String today,
                                   @Param("day60") String day60,
                                   @Param("userkeys") java.util.Collection<String> userkeys);
}
