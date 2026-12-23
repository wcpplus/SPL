package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfKeyevent;

import java.util.List;

/**
 * 关键事件（P4-F1）
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfKeyeventMapper extends SuperMapper<PerfKeyevent> {

    /** R49 周期删除级联：物理清除该周期全部关键事件 */
    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_KEYEVENT WHERE CYCLEID = #{cycleId}")
    int deleteByCycleId(@org.apache.ibatis.annotations.Param("cycleId") String cycleId);

    /**
     * F3-1 正式侧 Provider 取事件（§7.4）：该考核表有效关键事件，按发生日排序。
     * EVENTTYPE=NONE 的普通功过同样返回——引擎 has_event 条件自行按类型过滤，
     * 与试算侧 TdataRuntimeDataProvider 透传口径一致。
     */
    @Select("SELECT * FROM PERF_KEYEVENT WHERE CYCLEID = #{cycleId} AND SHEETID = #{sheetId} "
            + "AND STATE = '1' ORDER BY EVENTDATE, ID")
    List<PerfKeyevent> listBySheet(@Param("cycleId") String cycleId, @Param("sheetId") String sheetId);

    /**
     * F4 时间线查询：单考核表维度，供管理端人员抽屉/评分窗 view 端点使用
     * （调用方只有 sheetId；与 check-in 的 listBySheet 同形，STATE='1' 口径一致）。
     */
    @Select("SELECT * FROM PERF_KEYEVENT WHERE SHEETID = #{sheetId} AND STATE = '1' "
            + "ORDER BY EVENTDATE, ID")
    List<PerfKeyevent> listBySheetId(@Param("sheetId") String sheetId);
}
