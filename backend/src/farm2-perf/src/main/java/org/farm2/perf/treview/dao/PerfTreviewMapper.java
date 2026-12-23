package org.farm2.perf.treview.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.treview.domain.CycleGradeRow;
import org.farm2.perf.treview.domain.CycleOptionRow;
import org.farm2.perf.treview.domain.PerfTreview;

import java.util.List;

/**
 * 盘点项目主表 SQL；通用 CRUD 走 SuperMapper 反射，周期查询为本模块新写。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfTreviewMapper extends SuperMapper<PerfTreview> {

    /**
     * 已发布定档周期下拉（NOGRADE 列在 DAO 层此前零引用，此为全新落点）：
     * 周期 CSTATE='7' 且所属项目 NOGRADE='0'，按发布时间倒序。
     */
    @Select("SELECT C.ID AS id, C.NAME AS name, C.PROJECTID AS projectid, P.NAME AS projectname, "
            + "C.PUBLISHTIME AS publishtime "
            + "FROM PERF_CYCLE C JOIN PERF_PROJECT P ON P.ID = C.PROJECTID AND P.STATE = '1' "
            + "AND P.NOGRADE = '0' "
            + "WHERE C.STATE = '1' AND C.CSTATE = '7' "
            + "ORDER BY C.PUBLISHTIME DESC, C.CTIME DESC")
    List<CycleOptionRow> listPublishedGradeCycles();

    /**
     * 周期所属项目的等次字典信封（GRADEJSON.grades），轴"选周期快捷生成"的数据源。
     * 已发布周期项目等次定义稳定（发布强制校验），从活表读即可，无需构造冻结快照。
     */
    @Select("SELECT P.GRADEJSON FROM PERF_CYCLE C JOIN PERF_PROJECT P ON P.ID = C.PROJECTID AND P.STATE = '1' "
            + "WHERE C.ID = #{cycleId} AND C.STATE = '1' AND C.CSTATE = '7' AND P.NOGRADE = '0' LIMIT 1")
    String findCycleGradeJson(@Param("cycleId") String cycleId);

    /** 周期选择弹窗后台分页 WHERE 片段（关键字/项目/分类子树项目集合/空集短路） */
    String CYCLE_PAGE_WHERE = " FROM PERF_CYCLE C JOIN PERF_PROJECT P ON P.ID = C.PROJECTID AND P.STATE = '1' "
            + "AND P.NOGRADE = '0' WHERE C.STATE = '1' AND C.CSTATE = '7' ";

    @Select("<script>SELECT C.ID AS id, C.NAME AS name, C.PROJECTID AS projectid, P.NAME AS projectname, "
            + "C.PUBLISHTIME AS publishtime " + CYCLE_PAGE_WHERE
            + "<if test='keyword != null and keyword != \"\"'>AND (C.NAME LIKE CONCAT('%',#{keyword},'%') OR P.NAME LIKE CONCAT('%',#{keyword},'%')) </if>"
            + "<if test='projectId != null and projectId != \"\"'>AND C.PROJECTID = #{projectId} </if>"
            + "<if test='projectIds != null and projectIds.size() > 0'>AND C.PROJECTID IN "
            + "<foreach collection='projectIds' item='pid' open='(' separator=',' close=')'>#{pid}</foreach> </if>"
            + "<if test='emptyResult'>AND 1 = 0 </if>"
            + "ORDER BY C.PUBLISHTIME DESC, C.CTIME DESC LIMIT #{offset},#{pageSize}</script>")
    List<CycleOptionRow> cyclePage(@Param("keyword") String keyword, @Param("projectId") String projectId,
                                   @Param("projectIds") java.util.List<String> projectIds,
                                   @Param("emptyResult") boolean emptyResult,
                                   @Param("offset") long offset, @Param("pageSize") int pageSize);

    @Select("<script>SELECT COUNT(1) " + CYCLE_PAGE_WHERE
            + "<if test='keyword != null and keyword != \"\"'>AND (C.NAME LIKE CONCAT('%',#{keyword},'%') OR P.NAME LIKE CONCAT('%',#{keyword},'%')) </if>"
            + "<if test='projectId != null and projectId != \"\"'>AND C.PROJECTID = #{projectId} </if>"
            + "<if test='projectIds != null and projectIds.size() > 0'>AND C.PROJECTID IN "
            + "<foreach collection='projectIds' item='pid' open='(' separator=',' close=')'>#{pid}</foreach> </if>"
            + "<if test='emptyResult'>AND 1 = 0 </if></script>")
    int cyclePageCount(@Param("keyword") String keyword, @Param("projectId") String projectId,
                       @Param("projectIds") java.util.List<String> projectIds,
                       @Param("emptyResult") boolean emptyResult);

    /**
     * 周期正式参与人等次行（口径同 PerfRuleHistoryMapper 的 publishedParticipant 谓词，不反向依赖规则引擎）：
     * 正常分支 EXEMPTTYPE='0' AND SSTATE IN ('7','8') AND resultjson.resigned='false'；
     * 特殊处理分支 EXEMPTTYPE&lt;&gt;'0' AND SSTATE='9'（算参与、GRADE 为 NULL，落待归置带 MISS=1）。
     */
    @Select("SELECT S.OBJKEY AS objkey, S.OBJNAME AS objname, S.GRADE AS grade, "
            + "S.EXEMPTTYPE AS exempttype, S.SSTATE AS sstate, S.RESULTJSON AS resultjson, "
            + "S.ORGID AS orgid, S.ORGNAME AS orgname, S.POSTID AS postid, S.POSTNAME AS postname "
            + "FROM PERF_SHEET S WHERE S.STATE = '1' AND S.CYCLEID = #{cycleId} "
            + "AND ( (S.EXEMPTTYPE = '0' AND S.SSTATE IN ('7','8') "
            + "AND JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.resigned')) = 'false') "
            + "OR (S.EXEMPTTYPE <> '0' AND S.SSTATE = '9') )")
    List<CycleGradeRow> listCycleGradeRows(@Param("cycleId") String cycleId);
}
