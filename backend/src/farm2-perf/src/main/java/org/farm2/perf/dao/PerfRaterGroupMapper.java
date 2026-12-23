package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfRaterGroup;

import java.util.List;

/**
 * 360评价人组（P4-F1）
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfRaterGroupMapper extends SuperMapper<PerfRaterGroup> {

    /** 项目内全部有效组（按位次排序；设计器第四窗/周期装配用） */
    @Select("SELECT * FROM PERF_RATER_GROUP WHERE PROJECTID = #{projectId} AND STATE = '1' ORDER BY SORTCODE")
    List<PerfRaterGroup> findByProject(@Param("projectId") String projectId);

    /** 同项目组名查重（仅有效行；uk 物理兜底外的友好预查） */
    @Select("SELECT * FROM PERF_RATER_GROUP WHERE PROJECTID = #{projectId} AND NAME = #{name} "
            + "AND STATE = '1' LIMIT 1")
    PerfRaterGroup findByProjectAndName(@Param("projectId") String projectId, @Param("name") String name);

    /** 显式清空最少有效票（通用 update 跳过 null，单边清空也要落库） */
    @Update("UPDATE PERF_RATER_GROUP SET MINRATER = NULL WHERE ID = #{id}")
    int clearMinrater(@Param("id") String id);

    /** 显式清空评价人数 N（N 清空=全员） */
    @Update("UPDATE PERF_RATER_GROUP SET RATERCOUNT = NULL WHERE ID = #{id}")
    int clearRatercount(@Param("id") String id);

    /** 按 ID 批量查有效组（周期装配/启动校验 IN 查询防 N+1） */
    @Select("<script>SELECT * FROM PERF_RATER_GROUP WHERE STATE = '1' AND ID IN "
            + "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    List<PerfRaterGroup> findEnabledByIds(@Param("ids") java.util.Collection<String> ids);
}
