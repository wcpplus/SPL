package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfItype;

import java.util.List;

/**
 * 指标分类
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfItypeMapper extends SuperMapper<PerfItype> {

    /**
     * 全量指标×分类关系中的分类ID（徽标计数 Java 聚合用；rel 实体随 F6 交付，按表名直查）。
     * 口径 STATE &lt;&gt; '9'：排除已删除关系行（与删除保护同口径，不禁用排——禁用指标仍占归属）。
     */
    @Select("SELECT TYPEID FROM PERF_ITYPE_REL WHERE STATE <> '9'")
    List<String> findAllRefTypeids();

    /** 全部未删除指标数（虚拟根徽标；PERF_INDICATOR 实体 P1-F6 交付，按表名直查） */
    @Select("SELECT COUNT(*) FROM PERF_INDICATOR WHERE STATE <> '9'")
    int countAllIndicators();

    /**
     * 未分类指标数（「未分类」虚拟节点徽标）：有效指标在 perf_itype_rel 无任何有效归属行。
     * NOT EXISTS 口径与列表 TYPEID=UNCATEGORIZED 过滤完全同源，保证徽标数=点进去的列表数。
     */
    @Select("SELECT COUNT(*) FROM PERF_INDICATOR A WHERE A.STATE <> '9' AND NOT EXISTS ("
            + "SELECT 1 FROM PERF_ITYPE_REL R WHERE R.INDID = A.ID AND R.STATE <> '9')")
    int countUncategorizedIndicators();

    /**
     * 显式清空备注：通用 update 跳过 null 字段，备注从有值改为 null 需专用语句
     * （PerfTtagMapper.clearNote 同先例）
     */
    @Update("UPDATE ${tableName} SET NOTE = NULL WHERE ID = #{id}")
    int clearNote(@Param("tableName") String tableName, @Param("id") String id);
}
