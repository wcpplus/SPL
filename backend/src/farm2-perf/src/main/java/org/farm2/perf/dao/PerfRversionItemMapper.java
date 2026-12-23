package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfRversionItem;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.List;

@Mapper
public interface PerfRversionItemMapper extends SuperMapper<PerfRversionItem> {
    @Delete("DELETE FROM PERF_RVERSION_ITEM WHERE CYCLEID=#{cycleId}")
    int deleteByCycle(@Param("cycleId") String cycleId);

    @Select("SELECT * FROM PERF_RVERSION_ITEM WHERE VERSIONID=#{versionId} AND STATE='1' "
            + "ORDER BY IMPACTTYPE,CTIME,ID")
    List<PerfRversionItem> listByVersion(@Param("versionId") String versionId);
}
