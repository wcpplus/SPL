package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrJobLevel;

import java.util.List;

/**
 * 职级
 *
 * @author farm2-hr
 */
@Mapper
public interface HrJobLevelMapper extends SuperMapper<HrJobLevel> {

    /**
     * 查同序列职级（排序重排作用域，排除逻辑删除 STATE='9'）
     *
     * @return 按 SORTCODE 升序的职级列表
     */
    @Select("SELECT * FROM ${tableName} WHERE SERIESID = #{seriesid} AND STATE != '9' ORDER BY SORTCODE ASC")
    List<HrJobLevel> findBySeriesId(@Param("tableName") String tableName, @Param("seriesid") String seriesid);
}
