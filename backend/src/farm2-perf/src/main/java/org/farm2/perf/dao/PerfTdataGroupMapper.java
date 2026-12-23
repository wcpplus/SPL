package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfTdataGroup;

import java.util.List;

/**
 * 测试数据组级行
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfTdataGroupMapper extends SuperMapper<PerfTdataGroup> {

    /** 套内全部组级行（trycalc 全量装配/删套级联/覆盖统计） */
    @Select("SELECT * FROM PERF_TDATA_GROUP WHERE TDATAID = #{tdataId} AND STATE = '1'")
    List<PerfTdataGroup> findByTdataId(@Param("tdataId") String tdataId);

    /** 套×组单行（uk；无=null） */
    @Select("SELECT * FROM PERF_TDATA_GROUP WHERE TDATAID = #{tdataId} AND GROUPID = #{groupId} "
            + "AND STATE = '1' LIMIT 1")
    PerfTdataGroup findByTdataAndGroup(@Param("tdataId") String tdataId,
                                       @Param("groupId") String groupId);

    /** 删套级联：物理删除套内全部组级行 */
    @Delete("DELETE FROM PERF_TDATA_GROUP WHERE TDATAID = #{tdataId}")
    int deleteByTdataId(@Param("tdataId") String tdataId);

    /** 删组级联（PerfGroupServiceImpl.deleteGroup 末尾挂点） */
    @Delete("DELETE FROM PERF_TDATA_GROUP WHERE GROUPID = #{groupId}")
    int deleteByGroupId(@Param("groupId") String groupId);

    /** 删项目级联（冗余 PROJECTID 直查） */
    @Delete("DELETE FROM PERF_TDATA_GROUP WHERE PROJECTID = #{projectId}")
    int deleteByProjectId(@Param("projectId") String projectId);
}
