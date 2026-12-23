package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfRversion;
import java.util.List;

@Mapper
public interface PerfRversionMapper extends SuperMapper<PerfRversion> {
    @Select("SELECT ID FROM PERF_RVERSION WHERE CYCLEID=#{cycleId} AND STATE='1' ORDER BY CTIME,ID")
    List<String> listIdsByCycle(@Param("cycleId") String cycleId);

    @Delete("DELETE FROM PERF_RVERSION WHERE CYCLEID=#{cycleId}")
    int deleteByCycle(@Param("cycleId") String cycleId);

    @Select("SELECT * FROM PERF_RVERSION WHERE ID=#{id} AND STATE='1'")
    PerfRversion findVersionById(@Param("id") String id);

    @Select("SELECT * FROM PERF_RVERSION WHERE SHEETID=#{sheetId} AND STATE='1' ORDER BY VERSIONNO DESC")
    List<PerfRversion> listBySheet(@Param("sheetId") String sheetId);

    @Select("SELECT MAX(VERSIONNO) FROM PERF_RVERSION WHERE SHEETID=#{sheetId} AND STATE='1'")
    Integer maxVersionNo(@Param("sheetId") String sheetId);

    /** R3b 分派窗「本考核表结果已变更 N 次」提示：有效版本计数。 */
    @Select("SELECT COUNT(1) FROM PERF_RVERSION WHERE SHEETID=#{sheetId} AND STATE='1'")
    int countBySheet(@Param("sheetId") String sheetId);

    @Select("SELECT * FROM PERF_RVERSION WHERE CYCLEID=#{cycleId} AND STATE='1' "
            + "ORDER BY SHEETID,VERSIONNO DESC")
    List<PerfRversion> listByCycle(@Param("cycleId") String cycleId);

    @Select("SELECT V.* FROM PERF_RVERSION V INNER JOIN PERF_RVERSION_ITEM I ON I.VERSIONID=V.ID "
            + "WHERE I.SHEETID=#{sheetId} AND I.STATE='1' AND V.STATE='1' AND V.SHEETID != #{sheetId} "
            + "ORDER BY V.CTIME DESC,V.ID DESC")
    List<PerfRversion> listLinkedBySheet(@Param("sheetId") String sheetId);
}
