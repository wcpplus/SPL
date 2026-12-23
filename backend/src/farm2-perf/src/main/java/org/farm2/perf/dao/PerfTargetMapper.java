package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfTarget;

import java.util.List;
import java.util.Map;

/**
 * 战略目标
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfTargetMapper extends SuperMapper<PerfTarget> {

    /** 目标被指标绑定的数量（删除保护用；PERF_INDICATOR 实体 P1-F6 交付，按表名直查） */
    @Select("SELECT count(*) FROM PERF_INDICATOR WHERE STATE <> '9' AND TARGETID = #{targetId}")
    int countIndicatorRefs(@Param("targetId") String targetId);

    /**
     * F1b D-74 知情卡目标反推：批量按 ID 取有效目标（含 TREECODE/TGTLEVEL/NAME/TAGS），
     * 供祖先链内存补全；空集合由 DAO 短路，免非法 IN ()。
     * 注意：<script> 按 XML 解析，不等号必须写 !=，裸 <> 会在启动期 SAX 解析炸。
     */
    @Select({"<script>SELECT * FROM PERF_TARGET WHERE STATE != '9' AND ID IN ",
            "<foreach collection='ids' item='tid' open='(' separator=',' close=')'>#{tid}</foreach></script>"})
    List<PerfTarget> findByIds(@Param("ids") List<String> ids);

    /** 目标绑定的指标（ID+NAME，事件载荷受影响面用；按创建时间序） */
    @Select("SELECT ID, NAME FROM PERF_INDICATOR WHERE STATE <> '9' AND TARGETID = #{targetId} ORDER BY CTIME")
    List<Map<String, Object>> findIndicatorsByTarget(@Param("targetId") String targetId);

    /** 目标的对齐关系数量（删除时级联清理的留痕计数；PERF_TALIGN 实体 P1-F3 交付，按表名直查） */
    @Select("SELECT count(*) FROM PERF_TALIGN WHERE SRCID = #{targetId} OR DSTID = #{targetId}")
    int countAlignsByTarget(@Param("targetId") String targetId);

    /** 级联删除目标的对齐关系（对齐关系离开目标无意义，删除前由 Service 写 audit 留痕） */
    @Delete("DELETE FROM PERF_TALIGN WHERE SRCID = #{targetId} OR DSTID = #{targetId}")
    int deleteAlignsByTarget(@Param("targetId") String targetId);
}
