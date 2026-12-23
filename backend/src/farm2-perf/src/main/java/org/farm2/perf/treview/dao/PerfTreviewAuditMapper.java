package org.farm2.perf.treview.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.treview.domain.PerfTreviewAudit;

import java.util.List;

/**
 * 盘点留痕 SQL；只追加，插入走 SuperDao 反射，本接口只声明读口。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfTreviewAuditMapper extends SuperMapper<PerfTreviewAudit> {

    /** 全场流水（按时间倒序；定稿后由服务层转只读） */
    @Select("SELECT * FROM PERF_TREVIEW_AUDIT WHERE TREVIEWID = #{treviewId} ORDER BY CTIME DESC, ID DESC")
    List<PerfTreviewAudit> listByTreview(@Param("treviewId") String treviewId);

    /** 个人轨迹（详情窗，时间正序） */
    @Select("SELECT * FROM PERF_TREVIEW_AUDIT WHERE TREVIEWID = #{treviewId} AND MEMBERKEY = #{memberKey} "
            + "ORDER BY CTIME ASC, ID ASC")
    List<PerfTreviewAudit> listByMember(@Param("treviewId") String treviewId,
                                        @Param("memberKey") String memberKey);

    /** 物理删除项目全部留痕（仅作废项目批量清理时级联调用） */
    @Delete("DELETE FROM PERF_TREVIEW_AUDIT WHERE TREVIEWID = #{treviewId}")
    int deleteByTreview(@Param("treviewId") String treviewId);
}
