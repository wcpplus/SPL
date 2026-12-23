package org.farm2.auth.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.auth.domain.Role;

import java.util.List;

/**角色 
 * @author cbtg自动生成  2025-1-6 15:10:13 
 */
@Mapper
public interface RoleMapper extends SuperMapper<Role> {
    @Select("SELECT * FROM ${tableName} WHERE  KEYID = #{keyid} ")
    List<Role> findByKeyid(String tableName, String keyid);

    @Select("SELECT * FROM ${tableName} WHERE  NAME = #{name} ")
    List<Role> findByName(String tableName, String name);

    /**
     * 大小写不敏感的字段存在性判定。
     * 用于 KEYID 这类业务唯一键：DB 层不加唯一索引，靠 Service 校验；不区分大小写以避免 admin/ADMIN 视作两条。
     * 与 SuperMapper#isExist 的差异仅在于两侧 UPPER()。
     */
    @Select("SELECT COUNT(ID) FROM ${tableName} WHERE id != #{id} AND UPPER(${field}) = UPPER(#{value})")
    int isExistIgnoreCase(@Param("tableName") String tableName, String id, String field, String value);
}