package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfIndicator;

/**
 * 指标库
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfIndicatorMapper extends SuperMapper<PerfIndicator> {

    /** 按 INDKEY 查（唯一校验；物理删口径，无 STATE 过滤需求） */
    @Select("SELECT * FROM PERF_INDICATOR WHERE INDKEY = #{indkey}")
    PerfIndicator findByIndkey(@Param("indkey") String indkey);

    /** 各目标的直属绑定指标数（目标树/地图徽标；一条 GROUP BY 批量回填防 N+1；NONE 组由调用方忽略） */
    @Select("SELECT TARGETID AS TARGETID, COUNT(*) AS CNT FROM PERF_INDICATOR"
            + " WHERE STATE <> '9' GROUP BY TARGETID")
    List<java.util.Map<String, Object>> countGroupByTarget();

    /** 批量按 ID 取指标（/design 合并 gitems 防逐行 N+1；F4。
     *  注意：<script> 块按 XML 解析，SQL 里不能写裸 <>（启动期 SAX 解析炸），用 !=） */
    @Select({"<script>SELECT * FROM PERF_INDICATOR WHERE STATE != '9' AND ID IN ",
            "<foreach collection='ids' item='i' open='(' separator=',' close=')'>#{i}</foreach>",
            "</script>"})
    List<PerfIndicator> findByIds(@Param("ids") List<String> ids);

    /** 库级 i### 自动命名的当前最大号（F4，P2-20：INDKEY 形如 i+数字；无则 null。
     *  LEAST 钳制：手填 20 位纯数字 i 码时 CAST 超 Long.MAX 会映射 BigInteger 炸 MyBatis（审查 L4）） */
    @Select("SELECT MAX(LEAST(CAST(SUBSTRING(INDKEY, 2) AS UNSIGNED), 9223372036854775806))"
            + " FROM PERF_INDICATOR WHERE INDKEY REGEXP '^i[0-9]+$'")
    Long findMaxAutoIndkeyNum();

    /*------------ 通用 update 跳过 null：清空类字段专用 SET NULL（PerfTtag clearNote 先例） ------------*/

    /** 公式清空（R23：值定义已迁 perf_ivalue，公式与值类型无关，仅单条置空） */
    @Update("UPDATE PERF_INDICATOR SET SCOREFORMULA = NULL WHERE ID = #{id}")
    int clearScoreFormula(@Param("id") String id);

    @Update("UPDATE PERF_INDICATOR SET TAGS = NULL WHERE ID = #{id}")
    int clearTags(@Param("id") String id);

    @Update("UPDATE PERF_INDICATOR SET CONTENT = NULL WHERE ID = #{id}")
    int clearContent(@Param("id") String id);

    @Update("UPDATE PERF_INDICATOR SET NOTE = NULL WHERE ID = #{id}")
    int clearNote(@Param("id") String id);

    /** 解绑目标：只更新 TARGETID 一列（专语句避免全字段读-改-写覆盖并发修改），审计字段同步 */
    @Update("UPDATE PERF_INDICATOR SET TARGETID = 'NONE', ETIME = #{etime}, EUSERKEY = #{euserkey}"
            + " WHERE ID = #{id} AND STATE <> '9'")
    int unbindTarget(@Param("id") String id, @Param("etime") String etime,
                     @Param("euserkey") String euserkey);
}
