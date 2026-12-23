package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 测试数据套（P3-F6a：套 CRUD/启用切换/级联）
 *
 * @author farm2-perf
 */
@Repository
public class PerfTdataDao extends SuperDao {
    @Autowired
    private PerfTdataMapper perfTdataMapper;
    private static final String TABLE_NAME = "PERF_TDATA";
    private static final String PRIMARY_KEY = "ID";

    public PerfTdata findById(String id) {
        return perfTdataMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfTdata entity) {
        insert(perfTdataMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfTdata entity) {
        update(perfTdataMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfTdataMapper.deleteById(TABLE_NAME, id);
    }

    public List<PerfTdata> findByProject(String projectId) {
        return perfTdataMapper.findByProject(projectId);
    }

    public PerfTdata findActive(String projectId) {
        return perfTdataMapper.findActive(projectId);
    }

    public int deactivateAll(String projectId) {
        return perfTdataMapper.deactivateAll(projectId);
    }

    public int deleteByProjectId(String projectId) {
        return perfTdataMapper.deleteByProjectId(projectId);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfTdataMapper, query,
                generateSelectFields(PerfTdata.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }
}
