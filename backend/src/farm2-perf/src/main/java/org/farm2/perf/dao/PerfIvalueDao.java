package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfIvalue;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 指标值（随指标整体保存，不设独立维护端点）
 *
 * @author farm2-perf
 */
@Repository
public class PerfIvalueDao extends SuperDao {
    @Autowired
    private PerfIvalueMapper perfIvalueMapper;
    private static final String TABLE_NAME = "PERF_IVALUE";
    private static final String PRIMARY_KEY = "ID";

    public void insert(PerfIvalue entity) {
        insert(perfIvalueMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public List<PerfIvalue> findByIndid(String indid) {
        return perfIvalueMapper.findByIndid(indid);
    }

    /** 多指标批量取值（/design 合并 gitems 防 N+1；空集返回空表） */
    public List<PerfIvalue> findByIndids(List<String> indids) {
        if (indids == null || indids.isEmpty()) {
            return List.of();
        }
        return perfIvalueMapper.findByIndids(indids);
    }

    /** 删旧（指标保存重写值；uk(INDID,VALUEKEY) 不含 STATE 必须物理删） */
    public int deleteByIndid(String indid) {
        return perfIvalueMapper.deleteByIndid(indid);
    }
}
