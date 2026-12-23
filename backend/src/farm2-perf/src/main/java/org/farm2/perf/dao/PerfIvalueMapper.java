package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfIvalue;

import java.util.List;

/**
 * 指标值
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfIvalueMapper extends SuperMapper<PerfIvalue> {

    /** 指标的全部值（按位次升序；随指标保存删旧插新，恒物理删故无 STATE 过滤） */
    @Select("SELECT * FROM PERF_IVALUE WHERE INDID = #{indid} ORDER BY SORTCODE ASC, CTIME ASC")
    List<PerfIvalue> findByIndid(@Param("indid") String indid);

    /** 多指标批量取值（/design 合并 gitems 防逐行 N+1；F4） */
    @Select({"<script>SELECT * FROM PERF_IVALUE WHERE INDID IN ",
            "<foreach collection='indids' item='i' open='(' separator=',' close=')'>#{i}</foreach>",
            " ORDER BY INDID, SORTCODE ASC, CTIME ASC</script>"})
    List<PerfIvalue> findByIndids(@Param("indids") List<String> indids);

    /** 删旧（指标保存重写值/删除指标级联用；uk(INDID,VALUEKEY) 不含 STATE，必须物理删） */
    @Delete("DELETE FROM PERF_IVALUE WHERE INDID = #{indid}")
    int deleteByIndid(@Param("indid") String indid);
}
