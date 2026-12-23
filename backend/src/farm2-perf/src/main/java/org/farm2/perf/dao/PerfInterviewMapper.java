package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfInterview;

import java.util.List;

/** P6-8 单方版点评面谈 SQL：只按已有记录工作；点评人保存/确认带页面版本，单签即完成。 */
@Mapper
public interface PerfInterviewMapper extends SuperMapper<PerfInterview> {

    @Select("SELECT * FROM PERF_INTERVIEW WHERE SHEETID=#{sheetId} AND STATE='1' LIMIT 1")
    PerfInterview findBySheetId(@Param("sheetId") String sheetId);

    @Select("SELECT * FROM PERF_INTERVIEW WHERE ID=#{id} AND STATE='1' FOR UPDATE")
    PerfInterview lockById(@Param("id") String id);

    @Select("SELECT * FROM PERF_INTERVIEW WHERE SHEETID=#{sheetId} AND STATE='1' FOR UPDATE")
    PerfInterview lockBySheetId(@Param("sheetId") String sheetId);

    @Select("SELECT * FROM PERF_INTERVIEW WHERE STATE='1' AND CYCLEID=#{cycleId}")
    List<PerfInterview> findByCycleId(@Param("cycleId") String cycleId);

    /** 参与摘要：P6-8 收口为只认点评人（被点评人不再进菜单任务列表），列表不携带任何富文本正文。 */
    @Select("<script>SELECT I.ID,I.CYCLEID,I.SHEETID,I.INTERVIEWERKEY,I.INTERVIEWERNAME,I.INTVDATE,"
            + "I.CONTENTREV,I.RATERSIGN,I.RATERREV,I.RATERTIME,"
            + "I.FINISHTIME,I.CTIME "
            + "FROM PERF_INTERVIEW I JOIN PERF_SHEET S ON S.ID=I.SHEETID AND S.STATE='1' "
            + "JOIN PERF_CYCLE C ON C.ID=I.CYCLEID AND C.STATE='1' AND C.CSTATE='7' AND C.ARCHSTATE='0' "
            + "WHERE I.STATE='1' AND I.INTERVIEWERKEY=#{login} "
            + "<if test='cycleId != null and cycleId != \"\"'>AND I.CYCLEID=#{cycleId}</if> "
            + "<if test='keyword != null and keyword != \"\"'>AND S.OBJNAME LIKE #{keyword}</if> "
            + "ORDER BY C.ENDDATE DESC,C.PUBLISHTIME DESC,C.ID DESC,I.CTIME DESC,I.ID DESC "
            + "LIMIT #{offset},#{pageSize}</script>")
    List<PerfInterview> findParticipantPage(@Param("login") String login, @Param("cycleId") String cycleId,
                                            @Param("keyword") String keyword, @Param("offset") long offset,
                                            @Param("pageSize") int pageSize);

    @Select("<script>SELECT COUNT(1) FROM PERF_INTERVIEW I "
            + "JOIN PERF_SHEET S ON S.ID=I.SHEETID AND S.STATE='1' "
            + "JOIN PERF_CYCLE C ON C.ID=I.CYCLEID AND C.STATE='1' AND C.CSTATE='7' AND C.ARCHSTATE='0' "
            + "WHERE I.STATE='1' AND I.INTERVIEWERKEY=#{login} "
            + "<if test='cycleId != null and cycleId != \"\"'>AND I.CYCLEID=#{cycleId}</if> "
            + "<if test='keyword != null and keyword != \"\"'>AND S.OBJNAME LIKE #{keyword}</if></script>")
    int countParticipant(@Param("login") String login, @Param("cycleId") String cycleId,
                         @Param("keyword") String keyword);

    /**
     * P6-4 门户 E2：按周期集合批量取"我作为点评人"的办理摘要（不带正文）。
     * 口径与 {@link #findParticipantPage} 同源：只认 INTERVIEWERKEY、周期必须已发布(7)且非归档。
     * 每周期每表至多一条（uk 语义）；空集合由服务层短路，不拼非法 IN。
     */
    @Select("<script>SELECT I.ID AS INTERVIEWID, I.CYCLEID AS CYCLEID, I.SHEETID AS SHEETID, "
            + "I.INTERVIEWERKEY AS INTERVIEWERKEY "
            + "FROM PERF_INTERVIEW I "
            + "JOIN PERF_CYCLE C ON C.ID=I.CYCLEID AND C.STATE='1' AND C.CSTATE='7' AND C.ARCHSTATE='0' "
            + "WHERE I.STATE='1' AND I.INTERVIEWERKEY=#{login} "
            + "AND I.CYCLEID IN "
            + "<foreach collection='cycleIds' item='cid' open='(' separator=',' close=')'>#{cid}</foreach>"
            + "</script>")
    List<java.util.Map<String, Object>> findParticipantBrief(@Param("login") String login,
                                                              @Param("cycleIds") List<String> cycleIds);

    /**
     * P6-9 门户员工待办：我作为点评人、尚未提交完成（FINISHTIME 为空）的点评面谈明细。
     * 口径与 {@link #findParticipantPage} 同源：周期已发布(CSTATE=7)且非归档、考核表有效；
     * 不带富文本正文，只回列表展示与开窗定位所需字段，排序与参与列表一致。
     * LEFT JOIN 考核项目带方案名（项目软删落空为 null），门户待办以方案名为首标题。
     */
    @Select("SELECT I.ID AS INTERVIEWID, I.CYCLEID AS CYCLEID, I.SHEETID AS SHEETID, "
            + "C.NAME AS CYCLENAME, P.NAME AS PROJECTNAME, S.OBJKEY AS OBJKEY, S.OBJNAME AS OBJNAME, "
            + "I.INTERVIEWERNAME AS INTERVIEWERNAME, I.CTIME AS CTIME "
            + "FROM PERF_INTERVIEW I "
            + "JOIN PERF_SHEET S ON S.ID=I.SHEETID AND S.STATE='1' "
            + "JOIN PERF_CYCLE C ON C.ID=I.CYCLEID AND C.STATE='1' AND C.CSTATE='7' AND C.ARCHSTATE='0' "
            + "LEFT JOIN PERF_PROJECT P ON P.ID=C.PROJECTID AND P.STATE='1' "
            + "WHERE I.STATE='1' AND I.FINISHTIME IS NULL AND I.INTERVIEWERKEY=#{login} "
            + "ORDER BY C.ENDDATE DESC,C.PUBLISHTIME DESC,I.CTIME DESC,I.ID DESC")
    List<java.util.Map<String, Object>> findMyPendingInterviews(@Param("login") String login);

    /**
     * P6-9 HR 全局待办：按周期汇总未完成点评面谈数。
     * 不过滤 INTERVIEWERKEY——点评人空缺的缺口记录同样计入（HR 视角的待处理风险）；
     * 只统计已发布(7)非归档周期，无未完成记录的周期不出行，装配端按缺省 0 处理。
     */
    @Select("SELECT I.CYCLEID AS CYCLEID, COUNT(1) AS CNT "
            + "FROM PERF_INTERVIEW I "
            + "JOIN PERF_SHEET S ON S.ID=I.SHEETID AND S.STATE='1' "
            + "JOIN PERF_CYCLE C ON C.ID=I.CYCLEID AND C.STATE='1' AND C.CSTATE='7' AND C.ARCHSTATE='0' "
            + "WHERE I.STATE='1' AND I.FINISHTIME IS NULL "
            + "GROUP BY I.CYCLEID")
    List<java.util.Map<String, Object>> countPendingGroupByCycle();

    @Update("UPDATE PERF_INTERVIEW SET RATERCONTENT=#{content},INTVDATE=#{intvDate},"
            + "RATERSIGN=CASE WHEN #{contentChanged} THEN '0' ELSE RATERSIGN END,"
            + "RATERREV=CASE WHEN #{contentChanged} THEN NULL ELSE RATERREV END,"
            + "RATERHASH=CASE WHEN #{contentChanged} THEN NULL ELSE RATERHASH END,"
            + "RATERTIME=CASE WHEN #{contentChanged} THEN NULL ELSE RATERTIME END,"
            + "CONTENTREV=CONTENTREV+1,ETIME=#{now},EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND FINISHTIME IS NULL AND CONTENTREV=#{expectedRev}")
    int saveRaterContent(@Param("id") String id, @Param("content") String content,
                         @Param("contentChanged") boolean contentChanged, @Param("intvDate") String intvDate,
                         @Param("expectedRev") Integer expectedRev, @Param("now") String now,
                         @Param("editor") String editor);

    @Update("UPDATE PERF_INTERVIEW SET INTERVIEWERKEY=#{key},INTERVIEWERNAME=#{name},"
            + "RATERSIGN='0',RATERREV=NULL,RATERHASH=NULL,RATERTIME=NULL,ETIME=#{now},EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND FINISHTIME IS NULL AND INTERVIEWERKEY IS NULL")
    int fillMissingInterviewer(@Param("id") String id, @Param("key") String key, @Param("name") String name,
                               @Param("now") String now, @Param("editor") String editor);

    @Update("UPDATE PERF_INTERVIEW SET RATERSIGN='1',RATERREV=#{rev},RATERHASH=#{hash},RATERTIME=#{now},"
            + "ETIME=#{now},EUSERKEY=#{editor} WHERE ID=#{id} AND STATE='1' AND FINISHTIME IS NULL "
            + "AND CONTENTREV=#{expectedRev} AND RATERSIGN='0'")
    int signRater(@Param("id") String id, @Param("rev") Integer rev, @Param("hash") String hash,
                  @Param("expectedRev") Integer expectedRev, @Param("now") String now, @Param("editor") String editor);

    @Delete("DELETE FROM PERF_INTERVIEW WHERE CYCLEID = #{cycleId}")
    int deleteByCycleId(@Param("cycleId") String cycleId);

    @Delete("DELETE FROM PERF_INTERVIEW WHERE ID=#{id}")
    int deleteByInterviewId(@Param("id") String id);

    /**
     * P6-8 单方定稿：点评人确认有效即完成，不再要求第二方确认。
     * 点评面谈日期留空时兜底为提交日期（FINISHTIME 的 yyyyMMdd 前 8 位），已填则 COALESCE 保留原值。
     */
    @Update("UPDATE PERF_INTERVIEW SET FINISHTIME=#{now},"
            + "INTVDATE=COALESCE(INTVDATE,SUBSTRING(#{now},1,8)),"
            + "ETIME=#{now},EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND FINISHTIME IS NULL AND RATERSIGN='1'")
    int complete(@Param("id") String id, @Param("now") String now, @Param("editor") String editor);

    @Update("UPDATE PERF_INTERVIEW SET FINISHTIME=NULL,CONTENTREV=CONTENTREV+1,"
            + "RATERSIGN='0',RATERREV=NULL,RATERHASH=NULL,RATERTIME=NULL,"
            + "ETIME=#{now},EUSERKEY=#{editor} "
            + "WHERE ID=#{id} AND STATE='1' AND FINISHTIME IS NOT NULL")
    int reopen(@Param("id") String id, @Param("now") String now, @Param("editor") String editor);

    /** 发布内部批量建档；记录正文为空，缺唯一有效人只留NULL供“缺失”派生。 */
    @Insert("<script>INSERT INTO PERF_INTERVIEW (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,CYCLEID,SHEETID,"
            + "INTERVIEWERKEY,INTERVIEWERNAME,CONTENTREV,RATERSIGN) VALUES "
            + "<foreach collection='rows' item='row' separator=','>"
            + "(#{row.id},#{row.ctime},#{row.etime},#{row.cuserkey},#{row.euserkey},'1',#{row.cycleid},"
            + "#{row.sheetid},#{row.interviewerkey},#{row.interviewername},0,'0')"
            + "</foreach></script>")
    int batchInsert(@Param("rows") List<PerfInterview> rows);
}
