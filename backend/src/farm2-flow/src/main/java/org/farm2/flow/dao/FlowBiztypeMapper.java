package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowBiztype;

/**
 * 流程业务分组
 *
 * @author SPL
 */
@Mapper
public interface FlowBiztypeMapper extends SuperMapper<FlowBiztype> {

    /** 显式清空图标：通用 update 跳过 null 字段，无法把列置为 NULL */
    @Update("UPDATE ${tableName} SET ICON = NULL WHERE ID = #{id}")
    int clearIcon(@Param("tableName") String tableName, @Param("id") String id);
}
