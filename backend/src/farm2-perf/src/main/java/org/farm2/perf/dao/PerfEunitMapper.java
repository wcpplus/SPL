package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfEunit;

import java.util.List;

/**
 * 评分单元
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfEunitMapper extends SuperMapper<PerfEunit> {

    /** 项目内全部有效单元（/design；按组、位次排序，前端挂树用） */
    @Select("SELECT * FROM PERF_EUNIT WHERE PROJECTID = #{projectId} AND STATE = '1' "
            + "ORDER BY GROUPID, SORTCODE")
    List<PerfEunit> findAllByProject(@Param("projectId") String projectId);

    /** 同评价组全部有效单元（位次重排作用域，按 SORTCODE 升序） */
    @Select("SELECT * FROM PERF_EUNIT WHERE GROUPID = #{groupId} AND STATE = '1' ORDER BY SORTCODE")
    List<PerfEunit> findByGroup(@Param("groupId") String groupId);

    /**
     * F3-2a M3 批量按 ID 取评分单元（/mine 富化单元名防逐行 N+1），只取 ID/NAME 两列。
     */
    @Select({"<script>SELECT ID, NAME FROM PERF_EUNIT WHERE STATE = '1' AND ID IN ",
            "<foreach collection='ids' item='i' open='(' separator=',' close=')'>#{i}</foreach>",
            "</script>"})
    List<PerfEunit> findByIds(@Param("ids") List<String> ids);

    /** 同项目 UNITKEY 查重（uk 物理兜底外的友好预查） */
    @Select("SELECT * FROM PERF_EUNIT WHERE PROJECTID = #{projectId} AND UNITKEY = #{unitKey} LIMIT 1")
    PerfEunit findByProjectAndUnitKey(@Param("projectId") String projectId,
                                      @Param("unitKey") String unitKey);

    /** 显式清空只读回显（通用 update 跳过 null，清空=无回显） */
    @Update("UPDATE PERF_EUNIT SET SHOWUNITS = NULL WHERE ID = #{id}")
    int clearShowunits(@Param("id") String id);

    /** 显式清空单元权重（通用 update 跳过 null，清空=未配） */
    @Update("UPDATE PERF_EUNIT SET WEIGHT = NULL WHERE ID = #{id}")
    int clearWeight(@Param("id") String id);

    /** 显式清空字段级共填（通用 update 跳过 null；删挂接清理后空对象归 NULL，F4b） */
    @Update("UPDATE PERF_EUNIT SET RATABLEJSON = NULL WHERE ID = #{id}")
    int clearRatablejson(@Param("id") String id);

    /** 单列更新字段级共填（删挂接清理专用：不整行 update 防误触他列，F4b/P2-22） */
    @Update("UPDATE PERF_EUNIT SET RATABLEJSON = #{json} WHERE ID = #{id}")
    int updateRatablejson(@Param("id") String id, @Param("json") String json);

    /** 显式清空指标汇总公式（ITEMAGG 切回枚举时，通用 update 跳过 null） */
    @Update("UPDATE PERF_EUNIT SET FORMULAITEM = NULL WHERE ID = #{id}")
    int clearFormulaitem(@Param("id") String id);

    /** 显式清空回显字段配置（P4-echo：通用 update 跳过 null） */
    @Update("UPDATE PERF_EUNIT SET SHOWVALUEJSON = NULL WHERE ID = #{id}")
    int clearShowvaluejson(@Param("id") String id);

    /** 显式清空评价窗口（F2c-1：通用 update 跳过 null，清空=不配窗） */
    @Update("UPDATE PERF_EUNIT SET WINDJSON = NULL WHERE ID = #{id}")
    int clearWindjson(@Param("id") String id);

    /** 删组级联：物理删除组内全部单元（删评价组时与挂接同事务级联） */
    @Delete("DELETE FROM PERF_EUNIT WHERE GROUPID = #{groupId}")
    int deleteByGroupId(@Param("groupId") String groupId);

    /** 删项目级联：物理删除项目内全部单元 */
    @Delete("DELETE FROM PERF_EUNIT WHERE PROJECTID = #{projectId}")
    int deleteByProjectId(@Param("projectId") String projectId);
}
