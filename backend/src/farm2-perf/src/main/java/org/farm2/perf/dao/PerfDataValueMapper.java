package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfDataValue;

import java.util.List;
import java.util.Map;

/**
 * 数据池值（P4-F1 建表；F6-1 补作废/统计语句）。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfDataValueMapper extends SuperMapper<PerfDataValue> {

    /**
     * 池行作废（方案清单 cancelById 的批量形态：单条=ids 单元素）：
     * STATE 1→9 软删留痕，带 STATE='1' 谓词保证重复调用幂等；同时收口 ETIME/EUSERKEY。
     * 物理删除只由保留期清理（PerfDataRetainScanner，F6-5）执行。
     */
    @Update({"<script>UPDATE PERF_DATA_VALUE SET STATE = '9', ETIME = #{etime}, EUSERKEY = #{euserKey} ",
            "WHERE STATE = '1' AND ID IN ",
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>"})
    int cancelByIds(@Param("ids") List<String> ids,
                    @Param("etime") String etime,
                    @Param("euserKey") String euserKey);

    /**
     * 注册行有效数据量批量统计（F6-1 列表"数据量"列；只数 STATE=1，作废行不计）：
     * 一条 GROUP BY 覆盖当前页全部注册行，避免逐行 N+1；无数据的注册行不出现在结果里，调用方按 0 兜底。
     * 返回大写列 Map：REGISTERID/CNT。
     */
    @Select({"<script>SELECT REGISTERID, COUNT(*) AS CNT FROM PERF_DATA_VALUE ",
            "WHERE STATE = '1' AND REGISTERID IN ",
            "<foreach collection='registerIds' item='id' open='(' separator=',' close=')'>#{id}</foreach> ",
            "GROUP BY REGISTERID</script>"})
    List<Map<String, Object>> countValidByRegisterIds(@Param("registerIds") List<String> registerIds);

    /**
     * F6-4 取数：单注册行×单主体键在周期区间内的有效池行，确定性排序
     * OCCURDATE,RECEIVETIME,ID（first/last/median/trimmean 全部依赖该序）。
     * 机构上溯由调用方沿机构链逐主体调本语句，首个命中机构的全部区间行即折叠输入。
     */
    @Select("SELECT * FROM PERF_DATA_VALUE WHERE REGISTERID = #{registerId} "
            + "AND SUBJECTKEY = #{subjectKey} AND STATE = '1' "
            + "AND OCCURDATE >= #{beginDate} AND OCCURDATE <= #{endDate} "
            + "ORDER BY OCCURDATE ASC, RECEIVETIME ASC, ID ASC")
    List<PerfDataValue> listForExtract(@Param("registerId") String registerId,
                                       @Param("subjectKey") String subjectKey,
                                       @Param("beginDate") String beginDate,
                                       @Param("endDate") String endDate);

    /**
     * 按注册行物理删除池行（回收站彻底删除级联用，含 STATE=1/9 全部池行）：
     * 软删留痕语义由 perf_data_register.STATE=9 与 REGDATA_DELETE 审计承担，
     * 物理删是存储回收，不再逐行留审计。
     */
    @Delete({"<script>DELETE FROM PERF_DATA_VALUE WHERE REGISTERID IN ",
            "<foreach collection='registerIds' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>"})
    int deleteByRegisterIds(@Param("registerIds") List<String> registerIds);

    /**
     * F6-5 保留期清理：有池行的注册行 ID 去重列表（DISTINCT 配置规模有界）。
     * 不过滤注册行状态——软删注册行（STATE=9）名下池行由本清单兼扫（F6-1 遗留挂账③）。
     */
    @Select("SELECT DISTINCT REGISTERID FROM PERF_DATA_VALUE")
    List<String> listDistinctRegisterIds();

    /**
     * F6-5 看板定格来源失效检测：按池行 ID 批量回查状态。
     * 物理已删（保留期清理）的 ID 不会出现在结果里，调用方按"缺失=悬空"同口径判失效；
     * 返 ID/STATE 大写列窄行 Map，空集合由 Dao 层短路（禁 IN () 非法 SQL）。
     */
    @Select({"<script>SELECT ID, STATE FROM PERF_DATA_VALUE WHERE ID IN ",
        "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>"})
    List<Map<String, Object>> mapStatesByIds(@Param("ids") List<String> ids);

    /**
     * F6-5 保留期清理：按注册行保留期截止点物理删超期池行。
     * 基准列=RECEIVETIME（非 OCCURDATE，防错杀窗口外迟到数据），STATE 无关节（1 有效/9 作废同删）；
     * LIMIT 批量化，返本轮删除行数，调用方循环到小于批次即清完。
     */
    @Delete("DELETE FROM PERF_DATA_VALUE WHERE REGISTERID = #{registerId} "
            + "AND RECEIVETIME < #{cutoff} LIMIT #{batchSize}")
    int deleteExpiredByRegister(@Param("registerId") String registerId,
                                @Param("cutoff") String cutoff,
                                @Param("batchSize") int batchSize);
}
