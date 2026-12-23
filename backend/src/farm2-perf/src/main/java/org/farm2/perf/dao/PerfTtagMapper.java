package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfTtag;

/**
 * 目标标签
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfTtagMapper extends SuperMapper<PerfTtag> {

    /** 显式清空颜色：通用 update 跳过 null 字段，无法把列置为 NULL（flowBiztype clearIcon 先例） */
    @Update("UPDATE ${tableName} SET COLOR = NULL WHERE ID = #{id}")
    int clearColor(@Param("tableName") String tableName, @Param("id") String id);

    /** 显式清空备注：同上 */
    @Update("UPDATE ${tableName} SET NOTE = NULL WHERE ID = #{id}")
    int clearNote(@Param("tableName") String tableName, @Param("id") String id);


    /**
     * 标签被目标引用的数量（删除保护用）
     * <p>
     * 必须 FIND_IN_SET（TAGS 逗号串）：LIKE 子串会误配；排除已删除目标防脏数据虚增。
     * PERF_TARGET 表的实体在 P1-F2 交付，此处按表名直查（计数，无实体依赖）。
     */
    @Select("SELECT count(*) FROM PERF_TARGET WHERE STATE <> '9' AND FIND_IN_SET(#{tagkey}, IFNULL(TAGS,'')) > 0")
    int countTargetRefs(@Param("tagkey") String tagkey);
}
