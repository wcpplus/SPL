package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfCheckin;

import java.util.List;

/**
 * 过程沟通（P4-F1；F4 补时间线查询与进度清空语句）
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfCheckinMapper extends SuperMapper<PerfCheckin> {

    /** R49 周期删除级联：物理清除该周期全部目标确认/过程沟通 */
    @org.apache.ibatis.annotations.Delete("DELETE FROM PERF_CHECKIN WHERE CYCLEID = #{cycleId}")
    int deleteByCycleId(@org.apache.ibatis.annotations.Param("cycleId") String cycleId);

    /**
     * F4 时间线查询：该考核表有效过程沟通，按沟通业务日期排序（同日期再按登记时间）。
     * 历史 NULL 业务日期回落到 CTIME 前 8 位，保证老数据不沉底/飘顶；
     * STATE='1' 谓词与 PerfKeyeventMapper.listBySheet 照齐，两表时间线口径一致。
     */
    @Select("SELECT * FROM PERF_CHECKIN WHERE SHEETID = #{sheetId} AND STATE = '1' "
            + "ORDER BY COALESCE(CHECKDATE, SUBSTRING(CTIME, 1, 8)), CTIME, ID")
    List<PerfCheckin> listBySheet(@Param("sheetId") String sheetId);

    /**
     * F4 显式清空进度（SuperDao 通用 update 跳过 null 列，progress 传 null 时必须走本句；
     * 范式同 PerfProjectMapper.clearWarnjson）。
     */
    @Update("UPDATE PERF_CHECKIN SET PROGRESS = NULL WHERE ID = #{id}")
    int clearProgress(@Param("id") String id);
}
