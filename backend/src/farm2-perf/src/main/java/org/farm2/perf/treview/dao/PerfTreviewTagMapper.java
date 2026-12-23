package org.farm2.perf.treview.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.treview.domain.PerfTreviewTag;

/**
 * 人员标签关联 SQL；贴标功能随第三刀实现，本接口先备通用 CRUD 与级联物理删除。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfTreviewTagMapper extends SuperMapper<PerfTreviewTag> {

    /** 某成员全部标签（含软删，供唯一键内复活与全量保存比对） */
    @Select("SELECT * FROM PERF_TREVIEW_TAG WHERE TREVIEWID = #{treviewId} AND MEMBERKEY = #{memberKey}")
    List<PerfTreviewTag> listByMember(@Param("treviewId") String treviewId, @Param("memberKey") String memberKey);

    /** 项目当前有效标签（矩阵色点/筛选与详情展示） */
    @Select("SELECT * FROM PERF_TREVIEW_TAG WHERE TREVIEWID = #{treviewId} AND STATE = '1' ORDER BY CTIME, ID")
    List<PerfTreviewTag> listActiveByTreview(@Param("treviewId") String treviewId);

    @Update("UPDATE PERF_TREVIEW_TAG SET STATE = '0', ETIME = #{now}, EUSERKEY = #{editor} WHERE ID = #{id} AND STATE = '1'")
    int softRemove(@Param("id") String id, @Param("now") String now, @Param("editor") String editor);

    @Update("UPDATE PERF_TREVIEW_TAG SET STATE = '1', TAGNAMESNAP = #{tagName}, ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE ID = #{id} AND STATE = '0'")
    int reactivate(@Param("id") String id, @Param("tagName") String tagName,
                   @Param("now") String now, @Param("editor") String editor);

    /** 移出名单时撤销该成员全部有效标签，历史行与留痕保留 */
    @Update("UPDATE PERF_TREVIEW_TAG SET STATE = '0', ETIME = #{now}, EUSERKEY = #{editor} "
            + "WHERE TREVIEWID = #{treviewId} AND MEMBERKEY = #{memberKey} AND STATE = '1'")
    int softRemoveByMember(@Param("treviewId") String treviewId, @Param("memberKey") String memberKey,
                           @Param("now") String now, @Param("editor") String editor);

    /** 物理删除项目全部标签（仅作废项目批量清理时级联调用） */
    @Delete("DELETE FROM PERF_TREVIEW_TAG WHERE TREVIEWID = #{treviewId}")
    int deleteByTreview(@Param("treviewId") String treviewId);
}
