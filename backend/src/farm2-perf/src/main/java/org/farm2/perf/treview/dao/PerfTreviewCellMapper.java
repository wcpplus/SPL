package org.farm2.perf.treview.dao;

import org.apache.ibatis.annotations.*;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.treview.domain.PerfTreviewCell;

import java.util.List;

/**
 * 人员格位 SQL；行级 REVISION 乐观锁的 CAS 语句随第二刀校准功能加入，本刀先备批量落库与全量读。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfTreviewCellMapper extends SuperMapper<PerfTreviewCell> {

    /** 矩阵全量（单次拉取，前端分组/筛选，E8） */
    @Select("SELECT * FROM PERF_TREVIEW_CELL WHERE TREVIEWID = #{treviewId} AND STATE = '1'")
    List<PerfTreviewCell> listByTreview(@Param("treviewId") String treviewId);

    /** uk 定位 */
    @Select("SELECT * FROM PERF_TREVIEW_CELL WHERE TREVIEWID = #{treviewId} AND MEMBERKEY = #{memberKey} LIMIT 1")
    PerfTreviewCell findByBiz(@Param("treviewId") String treviewId, @Param("memberKey") String memberKey);

    /** 批量插入（生成矩阵时全员落格） */
    @Insert("<script>INSERT INTO PERF_TREVIEW_CELL (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,NOTE,"
            + "TREVIEWID,MEMBERKEY,GRADEX,GRADEY,MISSX,MISSY,ORIGX,ORIGY,CURX,CURY,SOURCETYPE,REVISION) VALUES "
            + "<foreach collection='rows' item='r' separator=','>"
            + "(#{r.id},#{r.ctime},#{r.etime},#{r.cuserkey},#{r.euserkey},'1',#{r.note},"
            + "#{r.treviewid},#{r.memberkey},#{r.gradex},#{r.gradey},#{r.missx},#{r.missy},"
            + "#{r.origx},#{r.origy},#{r.curx},#{r.cury},#{r.sourcetype},0)"
            + "</foreach></script>")
    int batchInsert(@Param("rows") List<PerfTreviewCell> rows);

    /** 重新生成矩阵前物理清旧格位（仅草稿态调用，由服务层把状态关口） */
    @Delete("DELETE FROM PERF_TREVIEW_CELL WHERE TREVIEWID = #{treviewId}")
    int deleteByTreview(@Param("treviewId") String treviewId);

    /** 态1 移出名单时清该成员格位（TR-32 同事务清理，留痕保留） */
    @Delete("DELETE FROM PERF_TREVIEW_CELL WHERE TREVIEWID = #{treviewId} AND MEMBERKEY = #{memberKey}")
    int deleteByMember(@Param("treviewId") String treviewId, @Param("memberKey") String memberKey);

    /** 行级乐观锁更新当前格（挪格/安置/恢复共用）：CAS 版本匹配才更新，返 0=冲突 */
    @Update("UPDATE PERF_TREVIEW_CELL SET CURX=#{curx}, CURY=#{cury}, SOURCETYPE=#{sourcetype}, "
            + "REVISION=REVISION+1, ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND REVISION=#{expectedRevision}")
    int casUpdateCurrent(@Param("id") String id, @Param("curx") String curx, @Param("cury") String cury,
                         @Param("sourcetype") String sourcetype, @Param("expectedRevision") Integer expectedRevision,
                         @Param("now") String now, @Param("editor") String editor);

    /** 重算单行（全字段刷新原始格+当前格）：CAS 版本匹配才更新，返 0=冲突（整笔回滚） */
    @Update("UPDATE PERF_TREVIEW_CELL SET GRADEX=#{gradex}, GRADEY=#{gradey}, MISSX=#{missx}, MISSY=#{missy}, "
            + "ORIGX=#{origx}, ORIGY=#{origy}, CURX=#{curx}, CURY=#{cury}, SOURCETYPE=#{sourcetype}, "
            + "REVISION=REVISION+1, ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND REVISION=#{expectedRevision}")
    int casRecalcRow(@Param("id") String id, @Param("gradex") String gradex, @Param("gradey") String gradey,
                     @Param("missx") String missx, @Param("missy") String missy,
                     @Param("origx") String origx, @Param("origy") String origy,
                     @Param("curx") String curx, @Param("cury") String cury,
                     @Param("sourcetype") String sourcetype, @Param("expectedRevision") Integer expectedRevision,
                     @Param("now") String now, @Param("editor") String editor);
}
