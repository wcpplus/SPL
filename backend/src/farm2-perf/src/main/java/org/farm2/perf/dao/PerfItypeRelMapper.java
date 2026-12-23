package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfItypeRel;

import java.util.List;

/**
 * 指标×分类关系
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfItypeRelMapper extends SuperMapper<PerfItypeRel> {

    /** 指标的归属分类 ID（CTIME 升序；随指标保存删旧插新，恒物理删故无 STATE 数据） */
    @Select("SELECT TYPEID FROM PERF_ITYPE_REL WHERE INDID = #{indid} AND STATE <> '9' ORDER BY CTIME")
    List<String> findTypeidsByIndid(@Param("indid") String indid);

    /** 删旧（指标保存重写归属/删除指标级联用；uk 不含 STATE，必须物理删否则重勾撞 uk） */
    @Delete("DELETE FROM PERF_ITYPE_REL WHERE INDID = #{indid}")
    int deleteByIndid(@Param("indid") String indid);
}
