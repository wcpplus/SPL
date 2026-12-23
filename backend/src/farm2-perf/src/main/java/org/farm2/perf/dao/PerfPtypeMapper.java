package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfPtype;

import java.util.List;

/**
 * 考核项目分类
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfPtypeMapper extends SuperMapper<PerfPtype> {

    /**
     * 全量项目分类→项目数（树节点 PROJECTCOUNT 徽标/删除保护用；六表物理删，直接计数）。
     * 直属口径（CATEGORYID 精确匹配），不做后代累计。
     */
    @Select("SELECT CATEGORYID, COUNT(*) AS CNT FROM PERF_PROJECT GROUP BY CATEGORYID")
    List<java.util.Map<String, Object>> countGroupByCategory();

    /**
     * 显式清空备注：通用 update 跳过 null 字段，备注从有值改为 null 需专用语句（同 perf_itype）。
     */
    @org.apache.ibatis.annotations.Update("UPDATE ${tableName} SET NOTE = NULL WHERE ID = #{id}")
    int clearNote(@org.apache.ibatis.annotations.Param("tableName") String tableName,
                  @org.apache.ibatis.annotations.Param("id") String id);
}
