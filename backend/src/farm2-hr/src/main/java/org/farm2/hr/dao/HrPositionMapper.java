package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrPosition;

import java.util.List;
import java.util.Map;

/**
 * 岗位
 *
 * @author farm2-hr
 */
@Mapper
public interface HrPositionMapper extends SuperMapper<HrPosition> {

    /**
     * 按机构分组统计岗位数（排除逻辑删除 STATE='9'）
     *
     * @return 行含 ORGID、CNT 两列
     */
    @Select("SELECT ORGID, COUNT(*) AS CNT FROM ${tableName} WHERE STATE != '9' GROUP BY ORGID")
    List<Map<String, Object>> countPositionsGroupByOrg(@Param("tableName") String tableName);

    /**
     * 查同机构岗位（排序重排作用域，排除逻辑删除 STATE='9'）
     *
     * @return 按 SORTCODE 升序的岗位列表
     */
    @Select("SELECT * FROM ${tableName} WHERE ORGID = #{orgid} AND STATE != '9' ORDER BY SORTCODE ASC")
    List<HrPosition> findByOrgId(@Param("tableName") String tableName, @Param("orgid") String orgid);

    /**
     * 按 ID 批量查岗位（排除逻辑删 STATE=9；F2a-1 绩效 3 型岗位命中批量通道）。
     * 入参空集合由 Dao 层拦截，不生成非法 IN ()。
     */
    @Select("<script>SELECT * FROM ${tableName} WHERE STATE != '9' AND ID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<HrPosition> findByIds(@Param("tableName") String tableName,
                               @Param("ids") java.util.Collection<String> ids);
}
