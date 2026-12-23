package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfTdata;

import java.util.List;

/**
 * 测试数据套
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfTdataMapper extends SuperMapper<PerfTdata> {

    /** 项目内全部套（套排序） */
    @Select("SELECT * FROM PERF_TDATA WHERE PROJECTID = #{projectId} AND STATE = '1' ORDER BY SORTCODE")
    List<PerfTdata> findByProject(@Param("projectId") String projectId);

    /** 项目内当前启用套（至多一行；无=null） */
    @Select("SELECT * FROM PERF_TDATA WHERE PROJECTID = #{projectId} AND ISACTIVE = '1' "
            + "AND STATE = '1' LIMIT 1")
    PerfTdata findActive(@Param("projectId") String projectId);

    /** 套启用切换第一步：项目内全部置 0（与置 1 同事务，ACTIVEGUARD 口径） */
    @Update("UPDATE PERF_TDATA SET ISACTIVE = '0' WHERE PROJECTID = #{projectId} AND ISACTIVE = '1'")
    int deactivateAll(@Param("projectId") String projectId);

    /** 删项目级联：物理删除项目内全部套（组级行由 Service 同事务级联） */
    @Delete("DELETE FROM PERF_TDATA WHERE PROJECTID = #{projectId}")
    int deleteByProjectId(@Param("projectId") String projectId);
}
