package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfAppealLog;

import java.util.List;

/**
 * 申诉处理日志自定义 SQL（P5-R3，详设 §9.4）。日志只追加，insert 走 SuperDao 通用反射通道。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfAppealLogMapper extends SuperMapper<PerfAppealLog> {

    /** 工单全过程时间线：按时间、ID 稳定排序（同秒多条保插入序）。 */
    @Select("SELECT * FROM PERF_APPEAL_LOG WHERE STATE='1' AND APPEALID=#{appealId} "
            + "ORDER BY CTIME, ID")
    List<PerfAppealLog> listByAppeal(@Param("appealId") String appealId);

    /** R3b 物理删除：工单级联清理（仅 purge 端点调用，普通取消走 ASTATE=5 不删日志）。 */
    @Delete("DELETE FROM PERF_APPEAL_LOG WHERE APPEALID=#{appealId}")
    int deleteByAppeal(@Param("appealId") String appealId);
}
