package org.farm2.auth.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.auth.domain.RoleActions;

import java.util.List;

/**
 * 角色权限
 *
 * @author cbtg自动生成  2025-1-7 10:07:59
 */
@Mapper
public interface RoleActionsMapper extends SuperMapper<RoleActions> {

    @Select("SELECT ACTIONSID FROM ${tableName} WHERE ROLEID = #{roleid}")
    List<String> findActionsByRoleId(@Param("tableName") String tableName, String roleid);


    @Select({"<script>",
            "SELECT ACTIONSID FROM ${tableName} WHERE ROLEID IN",
            "<foreach item='roleId' collection='roleIds' open='(' separator=',' close=')'>",
            "#{roleId}",
            "</foreach>",
            "</script>"})
    List<String> findActionsByRoleIds(@Param("tableName") String tableName, @Param("roleIds") List<String> roleIds);
}