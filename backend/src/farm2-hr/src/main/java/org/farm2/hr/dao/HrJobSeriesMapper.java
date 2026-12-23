package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrJobSeries;

import java.util.List;

/**
 * 岗位序列
 *
 * @author farm2-hr
 */
@Mapper
public interface HrJobSeriesMapper extends SuperMapper<HrJobSeries> {

    /**
     * 查全部有效序列（全局排序作用域，排除逻辑删除 STATE='9'）
     *
     * @return 按 SORTCODE 升序的序列列表
     */
    @Select("SELECT * FROM ${tableName} WHERE STATE != '9' ORDER BY SORTCODE ASC")
    List<HrJobSeries> findActive(@Param("tableName") String tableName);
}
