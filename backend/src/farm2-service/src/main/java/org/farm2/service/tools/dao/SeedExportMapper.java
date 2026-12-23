package org.farm2.service.tools.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 种子导出通用 Mapper：跨表取行（Map 行，列名为库表大写列）。
 * 注意：不用 SuperMapper 的泛型 T 方法——T=Map 时 MyBatis 泛型解析
 * 对 findById 等单值方法会错误返回 String（探针实证），
 * 本接口全部显式声明 Map 返回类型，绕开泛型推断。
 */
@Mapper
public interface SeedExportMapper {

    @Select("SELECT * FROM ${tableName}")
    List<Map<String, Object>> selectAll(@Param("tableName") String tableName);

    @Select("SELECT * FROM ${tableName} WHERE ID = #{id}")
    Map<String, Object> selectRowById(@Param("tableName") String tableName, @Param("id") String id);

    @Select("<script>SELECT * FROM ${tableName} WHERE ${column} = #{value}</script>")
    List<Map<String, Object>> selectRowsEq(@Param("tableName") String tableName,
                                           @Param("column") String column, @Param("value") String value);

    @Select("SELECT * FROM ${tableName} WHERE PARENTID = #{parentId}")
    List<Map<String, Object>> selectChildren(@Param("tableName") String tableName,
                                             @Param("parentId") String parentId);

    /** TREECODE 前缀取子树（含自身，按 CTIME 序；SuperMapper.findSubNodes 同款口径） */
    @Select("SELECT * FROM ${tableName} WHERE TREECODE LIKE CONCAT(#{treecode}, '%') ORDER BY CTIME")
    List<Map<String, Object>> selectSubtree(@Param("tableName") String tableName,
                                            @Param("treecode") String treecode);

    @Select("SELECT COLUMN_NAME FROM information_schema.COLUMNS "
            + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = #{tableName} ORDER BY ORDINAL_POSITION")
    List<String> columnNames(@Param("tableName") String tableName);
}
