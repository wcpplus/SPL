package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.perf.domain.ManagerLine;
import org.farm2.perf.domain.NameRow;
import org.farm2.perf.domain.OrgTreeCode;
import org.farm2.perf.domain.PersonProfile;

import java.util.Collection;
import java.util.List;

/**
 * 考核范围解析专用只读查询（P4-F1-3，跨 HR/Auth 模块直查，蓝本 HrEmpPositionMapper 口径）。
 * 全部查询统一带账号闸：farm2_local_user.STATE='1' 且 TYPE&lt;&gt;'9'（排除接口用户）。
 * 任职在任口径：hr_emp_position.STATE='1' AND ENDDATE='NONE'（主岗 ISMAIN='1'）。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfScopeMapper {

    /**
     * 岗位维：岗位上当前在任者（主岗/兼岗均算）。join 启用岗位，防已停用岗位残留任职。
     */
    @Select("<script>SELECT DISTINCT EP.USERKEY FROM HR_EMP_POSITION EP "
            + "JOIN HR_POSITION P ON EP.POSITIONID = P.ID "
            + "JOIN FARM2_LOCAL_USER U ON U.LOGINNAME = EP.USERKEY "
            + "WHERE EP.STATE = '1' AND EP.ENDDATE = 'NONE' AND P.STATE = '1' "
            + "AND U.STATE = '1' AND U.TYPE &lt;&gt; '9' AND EP.POSITIONID IN "
            + "<foreach collection='positionIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>"
            + "</script>")
    List<String> findUsersByPositionIds(@Param("positionIds") Collection<String> positionIds);

    /**
     * 机构维：所选机构及其 treecode 子树下，当前在任主岗的人。
     * O.TREECODE LIKE CONCAT(#{tc},'%') 命中机构自身与全部下级（treecode=父码+自身码）。
     */
    @Select("<script>SELECT DISTINCT EP.USERKEY FROM HR_EMP_POSITION EP "
            + "JOIN FARM2_LOCAL_ORG O ON EP.ORGID = O.ID "
            + "JOIN HR_POSITION P ON EP.POSITIONID = P.ID "
            + "JOIN FARM2_LOCAL_USER U ON U.LOGINNAME = EP.USERKEY "
            + "WHERE EP.STATE = '1' AND EP.ENDDATE = 'NONE' AND EP.ISMAIN = '1' "
            + "AND O.STATE = '1' AND P.STATE = '1' "
            + "AND U.STATE = '1' AND U.TYPE &lt;&gt; '9' AND ("
            + "<foreach collection='treeCodes' item='tc' separator=' OR '>"
            + "O.TREECODE LIKE CONCAT(#{tc},'%')</foreach>"
            + ")</script>")
    List<String> findMainUsersByOrgTreeCodes(@Param("treeCodes") Collection<String> treeCodes);

    /**
     * 按机构 ID 批量取 TREECODE（范围维存机构 ID；子树匹配靠 treecode 前缀）。
     */
    @Select("<script>SELECT ID AS id, TREECODE AS treecode FROM FARM2_LOCAL_ORG WHERE STATE = '1' AND ID IN "
            + "<foreach collection='orgIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>"
            + "</script>")
    List<OrgTreeCode> findOrgTreeCodes(@Param("orgIds") Collection<String> orgIds);

    /**
     * 按机构 TREECODE 前缀取子树全部机构 ID（P5-R2b 公示名单机构筛选）：
     * 考核表 ORGID 是启动时点快照，筛选把所选机构及其下级 ID 一次性展开后在内存匹配，
     * 不回查在任岗位，调岗不影响本场快照口径。入参为空由服务端短路。
     */
    @Select("<script>SELECT DISTINCT ID FROM FARM2_LOCAL_ORG WHERE STATE = '1' AND ("
            + "<foreach collection='treeCodes' item='tc' separator=' OR '>"
            + "TREECODE LIKE CONCAT(#{tc},'%')</foreach>)</script>")
    List<String> findOrgIdsByTreeCodes(@Param("treeCodes") Collection<String> treeCodes);

    /**
     * 角色维：角色业务键 KEYID（role_choose_win 选择器回传即 KEYID）→成员。
     */
    @Select("<script>SELECT DISTINCT U.LOGINNAME FROM FARM2_AUTH_USERROLE UR "
            + "JOIN FARM2_AUTH_ROLE R ON R.ID = UR.ROLEID "
            + "JOIN FARM2_LOCAL_USER U ON U.LOGINNAME = UR.USERKEY "
            + "WHERE R.STATE = '1' AND U.STATE = '1' AND U.TYPE &lt;&gt; '9' AND R.KEYID IN "
            + "<foreach collection='roleKeys' item='k' open='(' separator=',' close=')'>#{k}</foreach>"
            + "</script>")
    List<String> findUsersByRoleKeys(@Param("roleKeys") Collection<String> roleKeys);

    /**
     * 指定人维：loginname 批量过启用账号闸（拒绝停用/接口用户）。
     */
    @Select("<script>SELECT LOGINNAME FROM FARM2_LOCAL_USER "
            + "WHERE STATE = '1' AND TYPE &lt;&gt; '9' AND LOGINNAME IN "
            + "<foreach collection='loginnames' item='l' open='(' separator=',' close=')'>#{l}</foreach>"
            + "</script>")
    List<String> filterEnabledLoginnames(@Param("loginnames") Collection<String> loginnames);

    /**
     * 全部"当前在任主岗"登录名（POSTSCOPE 交集闸：空范围=全员时也要排除无主岗/离职者）。
     * F1-4 起补 JOIN 启用岗位：主岗挂停用岗位者不入考核（与岗位维口径一致）。
     */
    @Select("SELECT DISTINCT EP.USERKEY FROM HR_EMP_POSITION EP "
            + "JOIN HR_POSITION P ON EP.POSITIONID = P.ID AND P.STATE = '1' "
            + "JOIN FARM2_LOCAL_USER U ON U.LOGINNAME = EP.USERKEY "
            + "WHERE EP.STATE = '1' AND EP.ENDDATE = 'NONE' AND EP.ISMAIN = '1' "
            + "AND U.STATE = '1' AND U.TYPE <> '9'")
    List<String> findAllCurrentMainUsers();

    /**
     * 批量人员启动画像（F1-4）：一批登录名 → 在任主岗（机构/岗位）+姓名。
     * LEFT JOIN 容忍岗位/机构停用（postid/orgid 仍快照，名称落空）；一人可能多行
     * （多主岗脏数据），按 STARTDATE 倒序返回，调用方取首条；无主岗者不返回。
     */
    @Select("<script>SELECT EP.USERKEY AS userkey, U.NAME AS name, EP.ORGID AS orgid, "
            + "O.NAME AS orgname, EP.POSITIONID AS postid, P.NAME AS postname, "
            + "EP.STARTDATE AS startdate "
            + "FROM HR_EMP_POSITION EP "
            + "JOIN FARM2_LOCAL_USER U ON U.LOGINNAME = EP.USERKEY AND U.STATE = '1' "
            + "AND U.TYPE &lt;&gt; '9' "
            + "LEFT JOIN HR_POSITION P ON P.ID = EP.POSITIONID AND P.STATE = '1' "
            + "LEFT JOIN FARM2_LOCAL_ORG O ON O.ID = EP.ORGID AND O.STATE = '1' "
            + "WHERE EP.STATE = '1' AND EP.ENDDATE = 'NONE' AND EP.ISMAIN = '1' "
            + "AND EP.USERKEY IN "
            + "<foreach collection='userkeys' item='k' open='(' separator=',' close=')'>#{k}</foreach> "
            + "ORDER BY EP.USERKEY, EP.STARTDATE DESC, EP.ID</script>")
    List<PersonProfile> findPersonProfiles(@Param("userkeys") Collection<String> userkeys);

    /**
     * 批量现行直属上级（F1-4，MGRKEY 启动时点快照）：现行汇报行且上级账号启用。
     * MANAGERKEY='NONE'/上级停用离职/接口账号均不返回（调用方落 NONE）；一人多行时
     * 按 STARTDATE 倒序，调用方取首条。
     */
    @Select("<script>SELECT EM.USERKEY AS userkey, EM.MANAGERKEY AS managerkey, "
            + "EM.STARTDATE AS startdate "
            + "FROM HR_EMP_MANAGER EM "
            + "JOIN FARM2_LOCAL_USER MU ON MU.LOGINNAME = EM.MANAGERKEY "
            + "AND MU.STATE = '1' AND MU.TYPE &lt;&gt; '9' "
            + "WHERE EM.STATE = '1' AND EM.ENDDATE = 'NONE' AND EM.MANAGERKEY &lt;&gt; 'NONE' "
            + "AND EM.USERKEY IN "
            + "<foreach collection='userkeys' item='k' open='(' separator=',' close=')'>#{k}</foreach> "
            + "ORDER BY EM.USERKEY, EM.STARTDATE DESC, EM.ID</script>")
    List<ManagerLine> findCurrentManagerLines(@Param("userkeys") Collection<String> userkeys);

    /**
     * 机构子树下当前在任人员（F2b 圈定工作台机构筛选）：主兼岗全含（360 候选兼岗也算），
     * 不带账号闸——机构维度只管归属，停用/离职由账号状态维度独立筛（离职者在任岗已结束自然缺席）。
     */
    @Select("<script>SELECT DISTINCT EP.USERKEY FROM HR_EMP_POSITION EP "
            + "JOIN FARM2_LOCAL_ORG O ON EP.ORGID = O.ID AND O.STATE = '1' "
            + "WHERE EP.STATE = '1' AND EP.ENDDATE = 'NONE' AND ("
            + "<foreach collection='treeCodes' item='tc' separator=' OR '>"
            + "O.TREECODE LIKE CONCAT(#{tc},'%')</foreach>)</script>")
    List<String> findUsersByOrgTreeCodes(@Param("treeCodes") Collection<String> treeCodes);

    /**
     * 批量登录名→姓名（F1-4）：仅启用非接口账号；用于加人/上级/360 候选姓名冗余。
     */
    @Select("<script>SELECT LOGINNAME AS userkey, NAME AS name FROM FARM2_LOCAL_USER "
            + "WHERE STATE = '1' AND TYPE &lt;&gt; '9' AND LOGINNAME IN "
            + "<foreach collection='userkeys' item='k' open='(' separator=',' close=')'>#{k}</foreach>"
            + "</script>")
    List<NameRow> findNameRows(@Param("userkeys") Collection<String> userkeys);
}
