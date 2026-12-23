package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfGitem;

import java.util.List;

/**
 * 挂接指标
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfGitemMapper extends SuperMapper<PerfGitem> {

    /** 项目内全部有效挂接（/design；按组、位次排序，前端挂卡片用） */
    @Select("SELECT * FROM PERF_GITEM WHERE PROJECTID = #{projectId} AND STATE = '1' "
            + "ORDER BY GROUPID, SORTCODE")
    List<PerfGitem> findAllByProject(@Param("projectId") String projectId);

    /** 同评价组全部有效挂接（位次重排作用域/局部刷新，按 SORTCODE 升序） */
    @Select("SELECT * FROM PERF_GITEM WHERE GROUPID = #{groupId} AND STATE = '1' ORDER BY SORTCODE")
    List<PerfGitem> findByGroup(@Param("groupId") String groupId);

    /** 同组同指标查重（uk 物理兜底外的友好预查） */
    @Select("SELECT * FROM PERF_GITEM WHERE GROUPID = #{groupId} AND INDID = #{indid} AND STATE <> '9' LIMIT 1")
    PerfGitem findByGroupAndInd(@Param("groupId") String groupId, @Param("indid") String indid);

    /** 指标被有效挂接数（删指标拦截用，idx_perf_gitem_indid） */
    @Select("SELECT COUNT(1) FROM PERF_GITEM WHERE INDID = #{indid} AND STATE = '1'")
    int countByIndid(@Param("indid") String indid);

    /**
     * 批量统计指标各被多少个有效方案引用（按 PROJECTID 去重；同一方案多组挂接只算 1 个方案）。
     * 列表页"方案引用"列一条 GROUP BY 批量回填防 N+1；script foreach，空集合由 Dao 短路。
     * 口径：仅 STATE='1' 挂接；删项目/删组物理级联清 gitem，故行存在即方案有效。
     */
    @Select({"<script>SELECT INDID AS INDID, COUNT(DISTINCT PROJECTID) AS REFCOUNT FROM PERF_GITEM "
            + "WHERE STATE = '1' AND INDID IN ",
            "<foreach collection='indIds' item='id' open='(' separator=',' close=')'>#{id}</foreach> ",
            "GROUP BY INDID</script>"})
    List<java.util.Map<String, Object>> countRefProjectsByIndIds(@Param("indIds") java.util.Collection<String> indIds);

    /**
     * 指标的引用方案明细（一行=方案×评价组的挂接；uk(GROUPID,INDID) 决定每组至多 1 行）。
     * JOIN perf_project 取方案名/标识/发布态（P.STATE='1' 防御软删残留，与 findBriefByIds 同口径）；
     * LEFT JOIN perf_group 取组名/组型（删组级联清 gitem，落空仅兜底）。
     * 排序：方案创建时间倒序、组位次升序；Java 侧按 PROJECTID 分组成方案 DTO。
     */
    @Select("SELECT G.PROJECTID AS PROJECTID, P.NAME AS PROJECTNAME, P.PROKEY AS PROKEY, "
            + "P.PUBSTATE AS PUBSTATE, G.GROUPID AS GROUPID, GR.NAME AS GROUPNAME, GR.GROUPTYPE AS GROUPTYPE "
            + "FROM PERF_GITEM G "
            + "JOIN PERF_PROJECT P ON P.ID = G.PROJECTID AND P.STATE = '1' "
            + "LEFT JOIN PERF_GROUP GR ON GR.ID = G.GROUPID "
            + "WHERE G.INDID = #{indid} AND G.STATE = '1' "
            + "GROUP BY G.PROJECTID, P.NAME, P.PROKEY, P.PUBSTATE, G.GROUPID, GR.NAME, GR.GROUPTYPE "
            + "ORDER BY MAX(P.CTIME) DESC, MIN(GR.SORTCODE) ASC, G.GROUPID ASC")
    List<java.util.Map<String, Object>> findRefProjectRows(@Param("indid") String indid);

    /** 显式清空组内权重（通用 update 跳过 null，清空=未配） */
    @Update("UPDATE PERF_GITEM SET WEIGHT = NULL WHERE ID = #{id}")
    int clearWeight(@Param("id") String id);

    /** 显式清空动态行聚合（通用 update 跳过 null） */
    @Update("UPDATE PERF_GITEM SET AGGRFUNC = NULL WHERE ID = #{id}")
    int clearAggrfunc(@Param("id") String id);

    /** 显式清空三级目标值（通用 update 跳过 null） */
    @Update("UPDATE PERF_GITEM SET TARGETJSON = NULL WHERE ID = #{id}")
    int clearTargetjson(@Param("id") String id);

    /** 显式清空档分覆盖（F4b 起可写；通用 update 跳过 null） */
    @Update("UPDATE PERF_GITEM SET MAPJSON = NULL WHERE ID = #{id}")
    int clearMapjson(@Param("id") String id);

    /** 显式清空挂接级得分公式覆盖（R13；通用 update 跳过 null，清空=回退指标库公式） */
    @Update("UPDATE PERF_GITEM SET SCOREFORMULA = NULL WHERE ID = #{id}")
    int clearScoreformula(@Param("id") String id);

    /** 显式清空否决配置（F4b 起可写；通用 update 跳过 null） */
    @Update("UPDATE PERF_GITEM SET VETOJSON = NULL WHERE ID = #{id}")
    int clearVetojson(@Param("id") String id);

    /** 删组级联：物理删除组内全部挂接（删评价组时与单元同事务级联） */
    @Delete("DELETE FROM PERF_GITEM WHERE GROUPID = #{groupId}")
    int deleteByGroupId(@Param("groupId") String groupId);

    /** 删项目级联：物理删除项目内全部挂接 */
    @Delete("DELETE FROM PERF_GITEM WHERE PROJECTID = #{projectId}")
    int deleteByProjectId(@Param("projectId") String projectId);

    /**
     * 周期启动留档（F1-4）：口径快照专用窄更新，只写 SNAPJSON 一列、不刷 ETIME
     * （留档非业务编辑；项目级共享行多次启动互相覆盖=最近一次启动留档，
     * 历史以各周期 CONFJSON 为准）。内容源自库内字符串，不经自由文本无 emoji 风险。
     */
    @Update("UPDATE PERF_GITEM SET SNAPJSON = #{json} WHERE ID = #{id}")
    int updateSnapjson(@Param("id") String id, @Param("json") String json);
}
