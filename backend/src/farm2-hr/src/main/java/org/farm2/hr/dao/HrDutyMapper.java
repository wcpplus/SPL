package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrDuty;

import java.util.List;

/**
 * 职务
 *
 * @author farm2-hr
 */
@Mapper
public interface HrDutyMapper extends SuperMapper<HrDuty> {

    /**
     * 按 ID 批量查职务（排除逻辑删 STATE=9；F2a-1 绩效 4 型职务命中批量通道）。
     * 入参空集合由 Dao 层拦截，不生成非法 IN ()。
     */
    @Select("<script>SELECT * FROM ${tableName} WHERE STATE != '9' AND ID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<HrDuty> findByIds(@Param("tableName") String tableName,
                           @Param("ids") java.util.Collection<String> ids);
}
