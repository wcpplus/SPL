package org.farm2.auth.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.auth.domain.Parameter;

/**
 * 系统参数
 *
 * @author cbtg自动生成  2025-1-8 10:39:16
 */
@Mapper
public interface ParameterMapper extends SuperMapper<Parameter> {
    /**
     * 按参数键取一条
     * <p>
     * 加 ORDER BY + LIMIT 1 作防御：历史上曾因"同 key 被标过期后又插一条"产生重复行，
     * selectOne 会直接抛“Expected one result (or null) to be returned, but found: 2”，
     * 导致参数设置页整页报错。启动同步已会自愈清理重复行，此处兼底避免再次整页不可用。
     */
    @Select("SELECT * FROM ${tableName} WHERE PKEY = #{key} ORDER BY SOURCETYPE ASC, ETIME DESC LIMIT 1")
    Parameter findByKey(@Param("tableName") String tableName, @Param("key") String key);
}