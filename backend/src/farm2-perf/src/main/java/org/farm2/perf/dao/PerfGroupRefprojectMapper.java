package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfGroupRefproject;

import java.util.List;

/**
 * 引用组引用项目行 Mapper（物理删除，同 perf_group 口径）。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfGroupRefprojectMapper extends SuperMapper<PerfGroupRefproject> {

    /** 组内全部行（SORTCODE 升序） */
    @Select("SELECT * FROM perf_group_refproject WHERE GROUPID = #{groupId} ORDER BY SORTCODE")
    List<PerfGroupRefproject> findByGroup(@Param("groupId") String groupId);

    /** 项目内全部引用行（/design 骨架数据；按组、位次排序，与 eunit 同口径） */
    @Select("SELECT * FROM perf_group_refproject WHERE PROJECTID = #{projectId} ORDER BY GROUPID, SORTCODE")
    List<PerfGroupRefproject> findAllByProject(@Param("projectId") String projectId);

    /** 防环遍历：某项目（作为引用方）引用的全部项目 ID */
    @Select("SELECT DISTINCT REFPROJECTID FROM perf_group_refproject WHERE PROJECTID = #{ownerProjectId}")
    List<String> findRefTargets(@Param("ownerProjectId") String ownerProjectId);

    /** 引用了指定项目的引用方项目名（删项目拦截提示用；perf 域内跨表直读） */
    @Select("SELECT DISTINCT p.NAME FROM perf_group_refproject r "
            + "JOIN perf_project p ON r.PROJECTID = p.ID WHERE r.REFPROJECTID = #{refProjectId}")
    List<String> findReferencingProjectNames(@Param("refProjectId") String refProjectId);

    /** 同组同被引项目查重 */
    @Select("SELECT COUNT(1) FROM perf_group_refproject WHERE GROUPID = #{groupId} "
            + "AND REFPROJECTID = #{refProjectId}")
    int countDuplicate(@Param("groupId") String groupId, @Param("refProjectId") String refProjectId);

    /** 删组级联：物理删除该引用组的全部引用行（删组时同事务级联） */
    @Delete("DELETE FROM perf_group_refproject WHERE GROUPID = #{groupId}")
    int deleteByGroupId(@Param("groupId") String groupId);

    /** 删项目级联：本项目所有引用组的引用行 */
    @Delete("DELETE FROM perf_group_refproject WHERE PROJECTID = #{projectId}")
    int deleteByProjectId(@Param("projectId") String projectId);

    /*------------ 通用 update 跳过 null：清空类字段专用 SET NULL（PerfEunitMapper clearWeight 先例） ------------*/

    /** 清空权重（编辑时权重改为 null 的持久化） */
    @Update("UPDATE perf_group_refproject SET WEIGHT = NULL WHERE ID = #{id}")
    int clearWeight(@Param("id") String id);
}
