package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfDataBatch;

/**
 * 数据推送批次（P4-F1；F6-2 补批次号幂等查询）
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfDataBatchMapper extends SuperMapper<PerfDataBatch> {

    /**
     * 按业务批次号定位（uk_perf_data_batch_batchid）：接收幂等闸用，查无返 null。
     */
    @Select("SELECT * FROM PERF_DATA_BATCH WHERE BATCHID = #{batchId} LIMIT 1")
    PerfDataBatch findByBatchId(@Param("batchId") String batchId);
}
