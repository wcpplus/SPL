package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrEmpPosition;

/**
 * 员工任职
 *
 * @author farm2-hr
 */
@Mapper
public interface HrEmpPositionMapper extends SuperMapper<HrEmpPosition> {

    /**
     * 用户当前在任主岗的所属机构（STATE=1 + ENDDATE=NONE + ISMAIN=1）；无主岗返回 null。
     */
    @Select("SELECT ORGID FROM ${tableName} "
            + "WHERE USERKEY=#{userkey} AND STATE='1' AND ENDDATE='NONE' AND ISMAIN='1' LIMIT 1")
    String findMainOrgid(@Param("tableName") String tableName,
                         @Param("userkey") String userkey);

    /**
     * 在指定机构内找某职务（dutyid）的在任者：任职台账 join 岗位，
     * 命中岗位 DUTYID 且当前在任；排除锚点用户本人（不能把自己当作自己的上级机构负责人）。
     * 多人在任取任职记录创建最早者，结果确定。
     */
    //excludeUser 为 null 时不排除任何人（岗位基准）；非空时排除该用户
    @Select("SELECT EP.USERKEY FROM ${tableName} EP "
            + "JOIN HR_POSITION P ON EP.POSITIONID=P.ID "
            + "WHERE EP.STATE='1' AND EP.ENDDATE='NONE' "
            + "AND P.STATE='1' AND P.ORGID=#{orgid} AND P.DUTYID=#{dutyid} "
            + "AND (#{excludeUser} IS NULL OR EP.USERKEY <> #{excludeUser}) "
            + "ORDER BY EP.CTIME ASC LIMIT 1")
    String findDutyHolderInOrg(@Param("tableName") String tableName,
                               @Param("orgid") String orgid,
                               @Param("dutyid") String dutyid,
                               @Param("excludeUser") String excludeUser);

    /**
     * 岗位当前在任者（主岗）：STATE=1 + ENDDATE=NONE + ISMAIN=1；无在任者返回 null。
     * 多人在任取任职最早者，结果确定。
     */
    @Select("SELECT USERKEY FROM ${tableName} "
            + "WHERE POSITIONID=#{positionId} AND STATE='1' AND ENDDATE='NONE' AND ISMAIN='1' "
            + "ORDER BY CTIME ASC LIMIT 1")
    String findCurrentHolder(@Param("tableName") String tableName,
                             @Param("positionId") String positionId);

    /**
     * 多个岗位的全部当前在任者（POSITION 规则）：STATE=1 + ENDDATE=NONE，
     * 主岗/兼岗均算；只取启用状态岗位上的任职，去重并按登录名排序（结果确定）。
     */
    @Select("<script>SELECT DISTINCT EP.USERKEY FROM ${tableName} EP "
            + "JOIN HR_POSITION P ON EP.POSITIONID=P.ID "
            + "WHERE EP.STATE='1' AND EP.ENDDATE='NONE' AND P.STATE='1' AND EP.POSITIONID IN "
            + "<foreach collection='positionIds' item='pid' open='(' separator=',' close=')'>#{pid}</foreach> "
            + "ORDER BY EP.USERKEY</script>")
    java.util.List<String> findHoldersByPositionIds(@Param("tableName") String tableName,
                                                    @Param("positionIds") java.util.Collection<String> positionIds);

    /**
     * 员工管理分类专用：全部"当前主岗"员工登录名（ISMAIN=1 + STATE=1 + ENDDATE=NONE），不 join 维度表。
     * 与展示口径 getCurrentMainsInfo 完全同条件，但只取 USERKEY，避免逐条解析岗位/维度名的 N+1。
     */
    @Select("SELECT DISTINCT USERKEY FROM ${tableName} "
            + "WHERE ISMAIN='1' AND STATE='1' AND ENDDATE='NONE'")
    java.util.List<String> findCurrentMainUserKeys(@Param("tableName") String tableName);

    /** 当前主岗在指定岗位上的员工（筛选口径与列表"岗位"列一致：仅主岗） */
    @Select("SELECT DISTINCT USERKEY FROM ${tableName} "
            + "WHERE ISMAIN='1' AND STATE='1' AND ENDDATE='NONE' AND POSITIONID=#{positionid}")
    java.util.List<String> findUserKeysByPositionId(@Param("tableName") String tableName,
                                                    @Param("positionid") String positionid);

    /** 当前主岗岗位属于指定序列的员工（不限制岗位 STATE，与展示侧 findById 不区分停用岗位一致） */
    @Select("SELECT DISTINCT EP.USERKEY FROM ${tableName} EP "
            + "JOIN HR_POSITION P ON EP.POSITIONID=P.ID "
            + "WHERE EP.ISMAIN='1' AND EP.STATE='1' AND EP.ENDDATE='NONE' AND P.SERIESID=#{seriesid}")
    java.util.List<String> findUserKeysBySeriesId(@Param("tableName") String tableName,
                                                  @Param("seriesid") String seriesid);

    /** 当前主岗岗位属于指定职级的员工（不限制岗位 STATE，同上） */
    @Select("SELECT DISTINCT EP.USERKEY FROM ${tableName} EP "
            + "JOIN HR_POSITION P ON EP.POSITIONID=P.ID "
            + "WHERE EP.ISMAIN='1' AND EP.STATE='1' AND EP.ENDDATE='NONE' AND P.LEVELID=#{levelid}")
    java.util.List<String> findUserKeysByLevelId(@Param("tableName") String tableName,
                                                 @Param("levelid") String levelid);

    /** 当前主岗岗位属于指定职务的员工（岗位 DUTYID='NONE' 即无职务；不限制岗位 STATE，同上） */
    @Select("SELECT DISTINCT EP.USERKEY FROM ${tableName} EP "
            + "JOIN HR_POSITION P ON EP.POSITIONID=P.ID "
            + "WHERE EP.ISMAIN='1' AND EP.STATE='1' AND EP.ENDDATE='NONE' AND P.DUTYID=#{dutyid}")
    java.util.List<String> findUserKeysByDutyId(@Param("tableName") String tableName,
                                                @Param("dutyid") String dutyId);

    /**
     * 本月调岗人数（门户"本月人事变动"调岗格）：有效任职记录(STATE='1')中 CHANGETYPE='2' 调岗、
     * 任职开始日落 [from, to] 闭区间（yyyyMMdd），按人去重——一人当月多次调岗只计 1。
     */
    @Select("SELECT COUNT(DISTINCT USERKEY) FROM ${tableName} "
            + "WHERE STATE='1' AND CHANGETYPE='2' "
            + "AND STARTDATE >= #{from} AND STARTDATE <= #{to}")
    int countTransferUsersInRange(@Param("tableName") String tableName,
                                  @Param("from") String from,
                                  @Param("to") String to);

    /**
     * 批量解析"当前主岗"职等视野信息（智能体数据权限 M2 专用）：
     * 行键 USERKEY / ORGID / TREECODE / LEVELNUM / HASDUTY。
     * LEVELNUM=有效职等数值——岗位挂职务且职务配了管理职等时取职务职等（与
     * HrEmpManagerServiceInter.resolveEffectiveGradeNum 同一"职务优先"口径），否则取岗位专业职等；
     * 职等未维护（NONE/缺失/职等行被删）时 LEVELNUM 为 NULL，由调用方落哨兵（MAX_VALUE-1，fail-closed）。
     * HASDUTY='1' 表示主岗挂了职务（DUTYID≠NONE）。机构行被物理删除时 TREECODE 为 NULL（调用方子树判空集）。
     * 不限制岗位 STATE（与员工管理展示侧"停用岗位仍显示任职"口径一致）。
     */
    @Select("<script>SELECT EP.USERKEY AS USERKEY, P.ORGID AS ORGID, O.TREECODE AS TREECODE, "
            + "CASE WHEN P.DUTYID IS NOT NULL AND P.DUTYID &lt;&gt; 'NONE' "
            + "AND D.GRADEID IS NOT NULL AND D.GRADEID &lt;&gt; 'NONE' AND D.GRADEID &lt;&gt; '' "
            + "THEN DG.LEVELNUM ELSE PG.LEVELNUM END AS LEVELNUM, "
            + "CASE WHEN P.DUTYID IS NOT NULL AND P.DUTYID &lt;&gt; 'NONE' THEN '1' ELSE '0' END AS HASDUTY "
            + "FROM ${tableName} EP "
            + "JOIN HR_POSITION P ON EP.POSITIONID=P.ID "
            + "LEFT JOIN HR_DUTY D ON P.DUTYID=D.ID "
            + "LEFT JOIN HR_JOB_GRADE DG ON D.GRADEID=DG.ID "
            + "LEFT JOIN HR_JOB_GRADE PG ON P.GRADEID=PG.ID "
            + "LEFT JOIN FARM2_LOCAL_ORG O ON P.ORGID=O.ID "
            + "WHERE EP.ISMAIN='1' AND EP.STATE='1' AND EP.ENDDATE='NONE' "
            + "AND EP.USERKEY IN "
            + "<foreach collection='userkeys' item='uk' open='(' separator=',' close=')'>#{uk}</foreach>"
            + "</script>")
    java.util.List<java.util.Map<String, Object>> findMainGradeInfos(@Param("tableName") String tableName,
                                                                     @Param("userkeys") java.util.Collection<String> userkeys);

    /**
     * 一批员工的当前全部在任任职（STATE=1 + ENDDATE=NONE；主岗兼岗均返回），
     * 按登录名、主岗优先（ISMAIN 降序）、任职创建时间升序排列，结果确定。
     * 入参空集合由 Dao 层拦截，不生成非法 IN ()。
     */
    @Select("<script>SELECT * FROM ${tableName} WHERE STATE='1' AND ENDDATE='NONE' AND USERKEY IN "
            + "<foreach collection='userkeys' item='uk' open='(' separator=',' close=')'>#{uk}</foreach> "
            + "ORDER BY USERKEY, ISMAIN DESC, CTIME ASC</script>")
    java.util.List<HrEmpPosition> findCurrentPostsByUserKeys(@Param("tableName") String tableName,
                                                             @Param("userkeys") java.util.Collection<String> userkeys);

    /**
     * 人员结构环图（门户 KPI 扇区）：当前有效主岗（ISMAIN=1/STATE=1/ENDDATE=NONE）
     * JOIN 岗位取序列、JOIN 序列表取名，按序列去重计人。
     * 行键 SERIESID/SERIESNAME/CNT；不在任何序列主岗上的员工不入任何扇区，中心总数=各扇区合计。
     */
    @Select("SELECT P.SERIESID AS SERIESID, S.NAME AS SERIESNAME, "
            + "COUNT(DISTINCT EP.USERKEY) AS CNT FROM ${tableName} EP "
            + "JOIN HR_POSITION P ON EP.POSITIONID=P.ID "
            + "JOIN HR_JOB_SERIES S ON P.SERIESID=S.ID "
            + "WHERE EP.ISMAIN='1' AND EP.STATE='1' AND EP.ENDDATE='NONE' "
            + "GROUP BY P.SERIESID, S.NAME")
    java.util.List<java.util.Map<String, Object>> countCurrentMainsGroupBySeries(
            @Param("tableName") String tableName);
}
