package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfPublic;
import org.farm2.perf.dto.publicity.PerfPublicSearchQuery;
import org.farm2.perf.dto.publicity.PerfPublicSearchRecord;

import java.util.List;

/**
 * 对外公示名单（P5-R2b，详设 §9.2）。
 * uk_perf_public_sheet(CYCLEID,SHEETID) 在库级兜底同表不重复；全量保存的差集计算在
 * 周期行锁内完成，正常路径不会撞键。只读 JOIN 查询统一带 STATE='1' 骨架闸。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfPublicMapper extends SuperMapper<PerfPublic> {

    /** 全量保存新增分支：固定列批量 INSERT，list 必须非空（服务端 500/批分片）。 */
    @Insert("<script>INSERT INTO PERF_PUBLIC "
            + "(ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,NOTE,CYCLEID,SHEETID,OBJKEY,OBJNAME,ORGID,ORGNAME) VALUES "
            + "<foreach collection='list' item='it' separator=','>"
            + "(#{it.id},#{it.ctime},#{it.etime},#{it.cuserkey},#{it.euserkey},#{it.state},#{it.note},"
            + "#{it.cycleid},#{it.sheetid},#{it.objkey},#{it.objname},#{it.orgid},#{it.orgname})"
            + "</foreach></script>")
    void batchInsert(@Param("list") List<PerfPublic> list);

    /** 周期内全部有效名单行（全量保存差集与预选回显的基准）。 */
    @Select("SELECT * FROM PERF_PUBLIC WHERE STATE='1' AND CYCLEID=#{cycleId}")
    List<PerfPublic> listByCycle(@Param("cycleId") String cycleId);

    /** 周期内已选考核表 ID（管理端勾选态，不受当次筛选条件影响）。 */
    @Select("SELECT SHEETID FROM PERF_PUBLIC WHERE STATE='1' AND CYCLEID=#{cycleId}")
    List<String> listSheetIdsByCycle(@Param("cycleId") String cycleId);

    /**
     * 全量保存移除分支：按 (周期,考核表) 物理删除。空集合由服务端短路，
     * 禁止拼出非法 IN ()。返实际删除行数。
     */
    @Delete("<script>DELETE FROM PERF_PUBLIC WHERE CYCLEID=#{cycleId} AND SHEETID IN "
            + "<foreach collection='sheetIds' item='sid' open='(' separator=',' close=')'>#{sid}</foreach>"
            + "</script>")
    int deleteByCycleAndSheetIds(@Param("cycleId") String cycleId,
                                 @Param("sheetIds") List<String> sheetIds);

    /** R49 周期删除级联：物理清该周期全部名单行（含历史骨架外残留）。 */
    @Delete("DELETE FROM PERF_PUBLIC WHERE CYCLEID=#{cycleId}")
    int deleteByCycleId(@Param("cycleId") String cycleId);

    /** 删除零残留断言与运维核对用。 */
    @Select("SELECT COUNT(1) FROM PERF_PUBLIC WHERE STATE='1' AND CYCLEID=#{cycleId}")
    int countByCycle(@Param("cycleId") String cycleId);

    /** 公示跨周期查询共用字段与权限/筛选谓词；COUNT、全量候选和分页查询必须保持同一来源。 */
    String PUBLIC_SELECT = "SELECT C.ID AS cycleid, C.NAME AS cyclename, S.OBJNAME AS objname, "
            + "P.ORGNAME AS orgname, S.GRADE AS grade, S.TOTALSCORE AS totalScore, "
            + "C.PUBLISHBEGIN AS publishbegin, C.PUBLISHEND AS publishend ";
    String PUBLIC_FROM_WHERE = "FROM PERF_PUBLIC P "
            + "JOIN PERF_SHEET S ON S.ID=P.SHEETID AND S.CYCLEID=P.CYCLEID AND S.STATE='1' "
            + "JOIN PERF_CYCLE C ON C.ID=P.CYCLEID AND C.STATE='1' "
            + "WHERE P.STATE='1' AND C.CSTATE IN ('6','7') AND C.ARCHSTATE='0' "
            + "AND EXISTS (SELECT 1 FROM PERF_SHEET R "
            + "WHERE R.STATE='1' AND R.CYCLEID=C.ID AND R.OBJKEY=#{login}) "
            + "<if test=\"query.cycleName != null and query.cycleName != ''\">"
            + "AND C.NAME LIKE CONCAT('%',#{query.cycleName},'%') "
            + "</if>"
            + "<if test=\"query.objname != null and query.objname != ''\">"
            + "AND S.OBJNAME LIKE CONCAT('%',#{query.objname},'%') "
            + "</if>"
            + "<if test=\"query.publishDateFrom != null and query.publishDateFrom != ''\">"
            + "AND C.PUBLISHBEGIN &gt;= CONCAT(#{query.publishDateFrom},'000000') "
            + "</if>"
            + "<if test=\"query.publishDateTo != null and query.publishDateTo != ''\">"
            + "AND C.PUBLISHBEGIN &lt;= CONCAT(#{query.publishDateTo},'235959') "
            + "</if>"
            + "<if test=\"query.orgId != null and query.orgId != ''\">"
            + "AND P.ORGID IN (SELECT O.ID FROM FARM2_LOCAL_ORG O "
            + "JOIN FARM2_LOCAL_ORG ROOT ON ROOT.ID=#{query.orgId} AND ROOT.STATE='1' "
            + "WHERE O.STATE='1' AND O.TREECODE LIKE CONCAT(ROOT.TREECODE,'%')) "
            + "</if>";
    String PUBLIC_ORDER = "ORDER BY C.PUBLISHBEGIN DESC, C.PUBLISHEND DESC, S.OBJNAME, P.SHEETID ";

    /** 等次展示名筛选专用候选：需服务层按各周期冻结字典翻译后再过滤和手工分页。 */
    @Select("<script>" + PUBLIC_SELECT + PUBLIC_FROM_WHERE + PUBLIC_ORDER + "</script>")
    List<PerfPublicSearchRecord> searchPublicRows(@Param("query") PerfPublicSearchQuery query,
                                                  @Param("login") String login);

    /** 普通浏览的 SQL 总数：与分页查询共用同一权限和筛选谓词，避免每页全量加载。 */
    @Select("<script>SELECT COUNT(1) " + PUBLIC_FROM_WHERE + "</script>")
    int countPublicRows(@Param("query") PerfPublicSearchQuery query, @Param("login") String login);

    /** 普通浏览的 SQL 分页：稳定倒序 + LIMIT/OFFSET，服务层只读取当前页涉及的周期快照。 */
    @Select("<script>" + PUBLIC_SELECT + PUBLIC_FROM_WHERE + PUBLIC_ORDER
            + "LIMIT #{pageSize} OFFSET #{offset}</script>")
    List<PerfPublicSearchRecord> searchPublicPage(@Param("query") PerfPublicSearchQuery query,
                                                  @Param("login") String login,
                                                  @Param("pageSize") int pageSize,
                                                  @Param("offset") int offset);

    /**
     * P6-4 门户 E2：按周期集合统计各周期公示名单人数（行内"公示（N）"按钮的 N）。
     * 仅统计公示中（CSTATE=6）且非归档周期的有效名单行，与按钮显隐口径一致；
     * 无名单的周期不返行，由服务层补 0。空集合由服务层短路，不拼非法 IN。
     */
    @Select("<script>SELECT P.CYCLEID AS CYCLEID, COUNT(1) AS CNT FROM PERF_PUBLIC P "
            + "JOIN PERF_CYCLE C ON C.ID=P.CYCLEID AND C.STATE='1' AND C.ARCHSTATE='0' "
            + "AND C.CSTATE='6' "
            + "WHERE P.STATE='1' AND P.CYCLEID IN "
            + "<foreach collection='cycleIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach> "
            + "GROUP BY P.CYCLEID</script>")
    List<java.util.Map<String, Object>> countPublicByCycleIds(@Param("cycleIds") List<String> cycleIds);
}
