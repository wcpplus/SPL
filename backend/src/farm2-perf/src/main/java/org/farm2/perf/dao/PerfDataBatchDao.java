package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfDataBatch;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

/**
 * 数据推送批次（P4-F1）
 *
 * @author farm2-perf
 */
@Repository
public class PerfDataBatchDao extends SuperDao {
    @Autowired
    private PerfDataBatchMapper perfDataBatchMapper;
    private static String TABLE_NAME = "PERF_DATA_BATCH";
    private static String PRIMARY_KEY = "ID";

    public PerfDataBatch findById(String id) {
        return perfDataBatchMapper.findById(TABLE_NAME, id);
    }

    /** F6-2 批次幂等闸：按业务批次号定位，查无返 null */
    public PerfDataBatch findByBatchId(String batchId) {
        return perfDataBatchMapper.findByBatchId(batchId);
    }

    public void insert(PerfDataBatch entity) {
        insert(perfDataBatchMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfDataBatch entity) {
        update(perfDataBatchMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfDataBatchMapper.deleteById(TABLE_NAME, id);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfDataBatchMapper, query,
                generateSelectFields(PerfDataBatch.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfDataBatchMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
