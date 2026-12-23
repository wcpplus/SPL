package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfAudit;

/**
 * 统一审计日志
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfAuditMapper extends SuperMapper<PerfAudit> {

    /**
     * 删周期级联清理本周期归属审计。谓词由 PerfArchiveCatalog 字典生成
     * （表名全为代码常量、无外部输入，${} 只拼接固定结构，无注入面），
     * cycleId 走 #{} 预编译。全系统唯一调用点＝删周期流程，
     * 是审计表「只追加」纪律的唯一例外（归档离盘清理走 JDBC 独立通道）。
     */
    @Delete("DELETE A FROM PERF_AUDIT A WHERE ${predicate}")
    int deleteCycleScoped(@Param("cycleId") String cycleId, @Param("predicate") String predicate);
}
