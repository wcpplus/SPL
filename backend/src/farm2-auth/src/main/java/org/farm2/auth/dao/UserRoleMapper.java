package org.farm2.auth.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.auth.domain.UserRole;

import java.util.Collection;
import java.util.List;

/**用户角色 
 * @author cbtg自动生成  2025-1-7 12:31:51 
 */
@Mapper
public interface UserRoleMapper extends SuperMapper<UserRole> {
    @Select("SELECT ROLEID FROM ${tableName} WHERE USERKEY = #{loginname}")
    List<String> findRoleIdsByUserKey(@Param("tableName") String tableName, String loginname);

    /**
     * 查当前用户拥有角色的 KEYID（业务标识）：user_role.ROLEID 存的是角色 UUID，
     * 需关联 FARM2_AUTH_ROLE 取 KEYID。流程发起范围 SCOPEKEYS 的角色存的就是 KEYID，
     * 若直接拿 UUID 比对会永不命中（按角色授权看不到流程）。工作流发起范围校验用。
     */
    @Select("SELECT R.KEYID FROM ${tableName} UR "
            + "INNER JOIN FARM2_AUTH_ROLE R ON UR.ROLEID = R.ID "
            + "WHERE UR.USERKEY = #{loginname}")
    List<String> findRoleKeyidsByUserKey(@Param("tableName") String tableName, String loginname);

    /**
     * 反查：一批角色（按角色 KEYID）下的全部用户登录名（去重；工作流 ROLE 指派规则用）。
     * user_role.ROLEID 存的是角色 UUID，而流程侧持有的是角色 KEYID，故关联角色表按 KEYID 匹配；
     * 空集合给 NONE 占位，保证 SQL 合法。
     */
    @Select("<script>"
            + "SELECT DISTINCT UR.USERKEY FROM ${tableName} UR "
            + "INNER JOIN FARM2_AUTH_ROLE R ON UR.ROLEID = R.ID "
            + "WHERE R.KEYID IN "
            + "<foreach collection='roleIds' item='rid' open='(' separator=',' close=')'>#{rid}</foreach>"
            + "</script>")
    List<String> findUserkeysByRoleIds(@Param("tableName") String tableName,
                                       @Param("roleIds") Collection<String> roleIds);
}