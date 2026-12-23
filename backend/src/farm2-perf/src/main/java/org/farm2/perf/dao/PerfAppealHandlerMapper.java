package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.perf.domain.NameRow;

import java.util.List;

/**
 * 申诉处理人解析专用只读查询（P5-R3a，详设 §20.4 第 2 条）。
 *
 * <p>跨 auth 模块直查，回答 {@code ActionPermissionFace.has()} 回答不了的问题：
 * 指定动作键当前有哪些<b>启用且持权</b>的账号（候选人反查）、指定账号是否仍持权（写口硬校）。
 * 判定口径必须与 {@code FarmActionCheck.has()} 运行时五条语义逐项对齐：
 * <ol>
 *   <li>type=3 管理员隐式全通过 → OR U.TYPE='3'；</li>
 *   <li>精确授权：实际角色链 userrole→role→roleaction→actions，
 *       FIND_IN_SET 精确匹配（REPLACE 中文逗号，与 ActionsServiceImpl 同口径）；</li>
 *   <li>默认角色虚拟授权（farm2.config.permission.default.roles，不写 user_role）：
 *       默认角色持有该键时全员候选，角色 KEYID 由服务层解析后经 defaultRoleKeys 传入；</li>
 *   <li>配置通配符不收口：动作键既已种为 type=2 具体权限点，通配 key 一律不匹配，
 *       本接口只做 FIND_IN_SET 精确匹配（与 FarmActionCheck 第 3 道语义同结论）；</li>
 *   <li>框架隐式通配 FarmImplicitActions（search* 等六键）与 perfAppeal.* 无交集，不可能命中。</li>
 * </ol>
 * 默认菜单（farm2.config.permission.default.menus，现值 NONE）同口径兜底：菜单节点 ACTIONS
 * 含目标键时全员候选；参数为空集时整支跳过。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfAppealHandlerMapper {

    /**
     * 持权判定公共谓词（别名 U）：账号闸 STATE='1' AND TYPE&lt;&gt;'9' + 五语义四支 OR。
     * 入参 key 必须非空；defaultRoleKeys/defaultMenuKeys 为空集时对应 EXISTS 支整支不渲染。
     */
    String HOLDER_PREDICATE = "U.STATE='1' AND U.TYPE != '9' AND ("
            + "U.TYPE='3' "
            + "OR U.LOGINNAME IN ("
            + "SELECT UR.USERKEY FROM FARM2_AUTH_USERROLE UR "
            + "JOIN FARM2_AUTH_ROLE R ON R.ID=UR.ROLEID AND R.STATE='1' "
            + "JOIN FARM2_AUTH_ROLEACTION RA ON RA.ROLEID=R.ID "
            + "JOIN FARM2_AUTH_ACTIONS A ON A.ID=RA.ACTIONSID AND A.STATE='1' "
            + "WHERE FIND_IN_SET(#{key}, REPLACE(A.ACTIONS,'，',','))"
            + ") "
            + "<if test=\"defaultRoleKeys != null and defaultRoleKeys.size() > 0\">"
            + "OR EXISTS ("
            + "SELECT 1 FROM FARM2_AUTH_ROLE R2 "
            + "JOIN FARM2_AUTH_ROLEACTION RA2 ON RA2.ROLEID=R2.ID "
            + "JOIN FARM2_AUTH_ACTIONS A2 ON A2.ID=RA2.ACTIONSID AND A2.STATE='1' "
            + "WHERE R2.STATE='1' AND R2.KEYID IN "
            + "<foreach collection='defaultRoleKeys' item='rk' open='(' separator=',' close=')'>#{rk}</foreach> "
            + "AND FIND_IN_SET(#{key}, REPLACE(A2.ACTIONS,'，',','))"
            + ") "
            + "</if>"
            + "<if test=\"defaultMenuKeys != null and defaultMenuKeys.size() > 0\">"
            + "OR EXISTS ("
            + "SELECT 1 FROM FARM2_AUTH_ACTIONS A3 "
            + "WHERE A3.STATE='1' AND A3.MENUKEY IN "
            + "<foreach collection='defaultMenuKeys' item='mk' open='(' separator=',' close=')'>#{mk}</foreach> "
            + "AND FIND_IN_SET(#{key}, REPLACE(A3.ACTIONS,'，',','))"
            + ") "
            + "</if>"
            + ")";

    /**
     * 全部启用持权候选人（去重，按登录名排序）；三消费方之一：handler-candidates 候选人列表。
     */
    @Select("<script>SELECT DISTINCT U.LOGINNAME AS userkey, U.NAME AS name "
            + "FROM FARM2_LOCAL_USER U WHERE " + HOLDER_PREDICATE
            + " ORDER BY U.LOGINNAME</script>")
    List<NameRow> findCandidates(@Param("key") String key,
                                 @Param("defaultRoleKeys") List<String> defaultRoleKeys,
                                 @Param("defaultMenuKeys") List<String> defaultMenuKeys);

    /**
     * 启用持权候选人数；三消费方之二：开始公示零处理人硬闸（0 人回滚留 CSTATE=5）、
     * 总台 zeroHandler 实时软告警。COUNT(DISTINCT) 与候选人列表同源同尺。
     */
    @Select("<script>SELECT COUNT(DISTINCT U.LOGINNAME) "
            + "FROM FARM2_LOCAL_USER U WHERE " + HOLDER_PREDICATE + "</script>")
    int countCandidates(@Param("key") String key,
                        @Param("defaultRoleKeys") List<String> defaultRoleKeys,
                        @Param("defaultMenuKeys") List<String> defaultMenuKeys);

    /**
     * 单账号启用＋持权硬校（返计数 &gt;0 即通过）；三消费方之三：全部处理写口撤权/停用硬校。
     * 注解第一道门之后的服务层当前读，账号停用或被撤权在此拦下，不信前端、不信登录期快照。
     */
    @Select("<script>SELECT COUNT(1) FROM FARM2_LOCAL_USER U "
            + "WHERE U.LOGINNAME=#{login} AND " + HOLDER_PREDICATE + "</script>")
    int countHolding(@Param("login") String login, @Param("key") String key,
                     @Param("defaultRoleKeys") List<String> defaultRoleKeys,
                     @Param("defaultMenuKeys") List<String> defaultMenuKeys);
}
