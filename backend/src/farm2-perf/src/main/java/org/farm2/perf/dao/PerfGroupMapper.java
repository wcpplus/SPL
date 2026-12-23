package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfGroup;

import java.util.List;

/**
 * 项目内分组
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfGroupMapper extends SuperMapper<PerfGroup> {

    /** 项目根组（PARENTID='NONE'，每项目恰一行） */
    @Select("SELECT * FROM PERF_GROUP WHERE PROJECTID = #{projectId} AND PARENTID = 'NONE' LIMIT 1")
    PerfGroup findRootByProject(@Param("projectId") String projectId);

    /** 项目内全部有效组（前端构树后同父按 SORTCODE 排；量级=单项目方案） */
    @Select("SELECT * FROM PERF_GROUP WHERE PROJECTID = #{projectId} AND STATE = '1'")
    List<PerfGroup> findAllByProject(@Param("projectId") String projectId);

    /**
     * F3-2b 批量按 ID 取评价组（/mine 富化组名防逐行 N+1），取 ID/NAME/GROUPTYPE 三列；
     * F7-S3 刀6 起 GROUPTYPE 同步供列表 GROUPTYPE/FILLMODE 富化。
     */
    @Select({"<script>SELECT ID, NAME, GROUPTYPE FROM PERF_GROUP WHERE STATE = '1' AND ID IN ",
            "<foreach collection='ids' item='i' open='(' separator=',' close=')'>#{i}</foreach>",
            "</script>"})
    List<PerfGroup> findByIds(@Param("ids") List<String> ids);

    /** 同项目 GRPKEY 查重（uk 物理兜底外的友好预查） */
    @Select("SELECT * FROM PERF_GROUP WHERE PROJECTID = #{projectId} AND GRPKEY = #{grpkey} LIMIT 1")
    PerfGroup findByProjectAndGrpKey(@Param("projectId") String projectId, @Param("grpkey") String grpkey);

    /** 显式清空权重（通用 update 跳过 null 字段，权重清空用） */
    @org.apache.ibatis.annotations.Update("UPDATE PERF_GROUP SET WEIGHT = NULL WHERE ID = #{id}")
    int clearWeight(@Param("id") String id);

    /** 显式清空组上限分（通用 update 跳过 null 字段，上限清空=不限） */
    @org.apache.ibatis.annotations.Update("UPDATE PERF_GROUP SET MAXSCORE = NULL WHERE ID = #{id}")
    int clearMaxscore(@Param("id") String id);

    /** 显式清空正向加减分封顶（R5/F3；清空=不限） */
    @org.apache.ibatis.annotations.Update("UPDATE PERF_GROUP SET CAPPLUS = NULL WHERE ID = #{id}")
    int clearCapplus(@Param("id") String id);

    /** 显式清空负向加减分封顶（R5/F3；清空=不限） */
    @org.apache.ibatis.annotations.Update("UPDATE PERF_GROUP SET CAPMINUS = NULL WHERE ID = #{id}")
    int clearCapminus(@Param("id") String id);

    /** 显式清空只读他组引用（通用 update 跳过 null；F4 起可写） */
    @org.apache.ibatis.annotations.Update("UPDATE PERF_GROUP SET REFGROUPS = NULL WHERE ID = #{id}")
    int clearRefgroups(@Param("id") String id);

    /** 显式清空组公式（F5；切回枚举聚合/换场景时） */
    @org.apache.ibatis.annotations.Update("UPDATE PERF_GROUP SET FORMULA = NULL WHERE ID = #{id}")
    int clearFormula(@Param("id") String id);

    /** 显式清空外部参数声明（F5） */
    @org.apache.ibatis.annotations.Update("UPDATE PERF_GROUP SET PARAMJSON = NULL WHERE ID = #{id}")
    int clearParamjson(@Param("id") String id);

    /** 删项目级联：物理删除项目内全部分组（含根组） */
    @Delete("DELETE FROM PERF_GROUP WHERE PROJECTID = #{projectId}")
    int deleteByProjectId(@Param("projectId") String projectId);
}
