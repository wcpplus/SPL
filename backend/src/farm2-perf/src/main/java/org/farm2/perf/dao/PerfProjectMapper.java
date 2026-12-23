package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfProject;

import java.util.Collection;

/**
 * 考核项目
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfProjectMapper extends SuperMapper<PerfProject> {

    /** 按 PROKEY 查项目（全局 uk 查重用） */
    @Select("SELECT * FROM PERF_PROJECT WHERE PROKEY = #{prokey} LIMIT 1")
    PerfProject findByProkey(@Param("prokey") String prokey);

    /**
     * 按 ID 集合批量取有效项目窄行（门户方案名富化专用，只取 ID/NAME 两列）。
     * 项目软删除（STATE≠1）的行自然落空，调用端按缺省 null 处理；script foreach，空集合由 Dao 短路。
     */
    @Select({"<script>SELECT ID, NAME FROM PERF_PROJECT WHERE STATE = '1' AND ID IN ",
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>"})
    java.util.List<PerfProject> findBriefByIds(@Param("ids") Collection<String> ids);

    /**
     * 启用岗位存在数（POSTSCOPE/SCOPEJSON id 批量反查；HR_POSITION 跨模块只读直查，
     * 蓝本=绩效域对 PERF_* 表的按表名直查口径）。
     */
    @Select("<script>SELECT COUNT(*) FROM HR_POSITION WHERE STATE = '1' AND ID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int countEnabledPositions(@Param("ids") Collection<String> ids);

    /** 启用机构存在数（FARM2_LOCAL_ORG 跨模块只读直查） */
    @Select("<script>SELECT COUNT(*) FROM FARM2_LOCAL_ORG WHERE STATE = '1' AND ID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int countEnabledOrgs(@Param("ids") Collection<String> ids);

    /** 启用角色存在数（FARM2_AUTH_ROLE 跨模块只读直查；范围角色维存业务键 KEYID，
     *  role_choose_win 选择器回传即 KEYID；成员解析时按 KEYID→ID 关联 userrole） */
    @Select("<script>SELECT COUNT(*) FROM FARM2_AUTH_ROLE WHERE STATE = '1' AND KEYID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int countEnabledRoles(@Param("ids") Collection<String> ids);

    /** 启用真实人员账号数（FARM2_LOCAL_USER：STATE=1 且 TYPE&lt;&gt;'9' 排除接口用户） */
    @Select("<script>SELECT COUNT(*) FROM FARM2_LOCAL_USER WHERE STATE = '1' AND TYPE &lt;&gt; '9' "
            + "AND LOGINNAME IN "
            + "<foreach collection='logins' item='login' open='(' separator=',' close=')'>#{login}</foreach>"
            + "</script>")
    int countEnabledUsers(@Param("logins") Collection<String> logins);

    /** R4F：指定点评人按登录名实时反查启用真人账号，姓名不信客户端。 */
    @Select("SELECT LOGINNAME AS userkey,NAME AS name FROM FARM2_LOCAL_USER "
            + "WHERE LOGINNAME=#{login} AND STATE='1' AND TYPE!='9'")
    org.farm2.perf.domain.NameRow findEnabledUser(@Param("login") String login);

    /** R4F：发布时批量核验冻结上级/指定人当前是否仍是启用真人账号。 */
    @Select("<script>SELECT LOGINNAME AS userkey,NAME AS name FROM FARM2_LOCAL_USER "
            + "WHERE STATE='1' AND TYPE!='9' AND LOGINNAME IN "
            + "<foreach collection='logins' item='login' open='(' separator=',' close=')'>#{login}</foreach>"
            + "</script>")
    java.util.List<org.farm2.perf.domain.NameRow> findEnabledUsersByLogins(
            @Param("logins") Collection<String> logins);

    /** 显式清空适用岗位（通用 update 跳过 null 字段，全员=NULL 需要专用语句） */
    @Update("UPDATE PERF_PROJECT SET POSTSCOPE = NULL WHERE ID = #{id}")
    int clearPostscope(@Param("id") String id);

    /** 显式清空备注（同 itype clearNote 口径） */
    @Update("UPDATE PERF_PROJECT SET NOTE = NULL WHERE ID = #{id}")
    int clearNote(@Param("id") String id);

    /** 显式清空周期锚点（通用 update 跳过 null 列；锚点改回默认/改不定期需置 NULL） */
    @Update("UPDATE PERF_PROJECT SET CYCLEANCHOR = NULL WHERE ID = #{id}")
    int clearCycleanchor(@Param("id") String id);

    /** 显式清空目标确认期限（通用 update 跳过 null；免确认/不限期需置 NULL） */
    @Update("UPDATE PERF_PROJECT SET CONFIRMDAYS = NULL WHERE ID = #{id}")
    int clearConfirmdays(@Param("id") String id);

    /** F5 显式清空催办配置（通用 update 跳过 null；windowRemindDays 传 0 清空时走本句） */
    @Update("UPDATE PERF_PROJECT SET WARNJSON = NULL WHERE ID = #{id}")
    int clearWarnjson(@Param("id") String id);

    /** 非统一指定模式时同时清指定人两列，防旧指定人回潮。 */
    @Update("UPDATE PERF_PROJECT SET INTERVIEWKEY=NULL,INTERVIEWNAME=NULL WHERE ID=#{id}")
    int clearInterviewAssignee(@Param("id") String id);

    /**
     * 方案配置保存后回草稿（PUB-2）：条件谓词保证已是草稿时零行影响，
     * 各定义类 service 写口可幂等随处调，不污染 ETIME。
     */
    @Update("UPDATE PERF_PROJECT SET PUBSTATE='0' WHERE ID=#{id} AND PUBSTATE='1'")
    int touchDraft(@Param("id") String id);

    /** 发布/撤回专用翻转（PUB-5/PUB-7），状态值服务端白名单给值，不走通用 update */
    @Update("UPDATE PERF_PROJECT SET PUBSTATE=#{state} WHERE ID=#{id}")
    int updatePubstate(@Param("id") String id, @Param("state") String state);
}
