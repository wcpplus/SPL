package org.farm2.perf.treview.dao;

import org.apache.ibatis.annotations.*;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.treview.domain.PerfTreviewMember;

import java.util.List;

/**
 * 盘点成员 SQL；联合唯一索引 (TREVIEWID,MEMBERKEY) 内软删行复用（重新加入复活，不物理删）。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfTreviewMemberMapper extends SuperMapper<PerfTreviewMember> {

    /** 项目全部成员行（含 STATE=0 已移出，供 uk 定位复活；名单展示用 listActive） */
    @Select("SELECT * FROM PERF_TREVIEW_MEMBER WHERE TREVIEWID = #{treviewId}")
    List<PerfTreviewMember> listByTreview(@Param("treviewId") String treviewId);

    /** 在名单成员（STATE=1，唯一人员边界） */
    @Select("SELECT * FROM PERF_TREVIEW_MEMBER WHERE TREVIEWID = #{treviewId} AND STATE = '1' ORDER BY CTIME")
    List<PerfTreviewMember> listActiveByTreview(@Param("treviewId") String treviewId);

    /** uk 定位（含软删行），无则 null */
    @Select("SELECT * FROM PERF_TREVIEW_MEMBER WHERE TREVIEWID = #{treviewId} AND MEMBERKEY = #{memberKey} LIMIT 1")
    PerfTreviewMember findByBiz(@Param("treviewId") String treviewId, @Param("memberKey") String memberKey);

    /** 批量插入（生成名单） */
    @Insert("<script>INSERT INTO PERF_TREVIEW_MEMBER (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,NOTE,"
            + "TREVIEWID,MEMBERKEY,NAMESNAP,ORGNAMESNAP,POSTNAMESNAP,JOINSOURCE) VALUES "
            + "<foreach collection='rows' item='r' separator=','>"
            + "(#{r.id},#{r.ctime},#{r.etime},#{r.cuserkey},#{r.euserkey},'1',#{r.note},"
            + "#{r.treviewid},#{r.memberkey},#{r.namesnap},#{r.orgnamesnap},#{r.postnamesnap},#{r.joinsource})"
            + "</foreach></script>")
    int batchInsert(@Param("rows") List<PerfTreviewMember> rows);

    /** 软删行复活并刷新入册快照与入册方式（重新加入走此口，保住 uk 不撞） */
    @Update("UPDATE PERF_TREVIEW_MEMBER SET STATE='1', NAMESNAP=#{namesnap}, ORGNAMESNAP=#{orgnamesnap}, "
            + "POSTNAMESNAP=#{postnamesnap}, JOINSOURCE=#{joinSource}, ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE ID=#{id}")
    int reactivate(@Param("id") String id, @Param("namesnap") String namesnap,
                   @Param("orgnamesnap") String orgnamesnap, @Param("postnamesnap") String postnamesnap,
                   @Param("joinSource") String joinSource, @Param("now") String now,
                   @Param("editor") String editor);

    /** 移出名单软删（TR-32，留痕保留；格位/标签由服务层同事务清理） */
    @Update("UPDATE PERF_TREVIEW_MEMBER SET STATE='0', ETIME=#{now}, EUSERKEY=#{editor} WHERE ID=#{id}")
    int softRemove(@Param("id") String id, @Param("now") String now, @Param("editor") String editor);

    /** 物理删除项目全部成员（仅作废项目批量清理时级联调用） */
    @Delete("DELETE FROM PERF_TREVIEW_MEMBER WHERE TREVIEWID = #{treviewId}")
    int deleteByTreview(@Param("treviewId") String treviewId);

    /** 批量移出名单（多选删除）：按项目+登录名集合软删在名单行，返回影响行数 */
    @Update("<script>UPDATE PERF_TREVIEW_MEMBER SET STATE='0', ETIME=#{now}, EUSERKEY=#{editor} "
            + "WHERE TREVIEWID=#{treviewId} AND STATE='1' AND MEMBERKEY IN "
            + "<foreach collection='memberKeys' item='k' open='(' separator=',' close=')'>#{k}</foreach></script>")
    int batchSoftRemove(@Param("treviewId") String treviewId, @Param("memberKeys") List<String> memberKeys,
                        @Param("now") String now, @Param("editor") String editor);
}
