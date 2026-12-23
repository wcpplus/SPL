package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfTdataGroup;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 测试数据组级行（P3-F6a：组级 DATAJSON 读写/三级联）
 *
 * @author farm2-perf
 */
@Repository
public class PerfTdataGroupDao extends SuperDao {
    @Autowired
    private PerfTdataGroupMapper perfTdataGroupMapper;
    private static final String TABLE_NAME = "PERF_TDATA_GROUP";
    private static final String PRIMARY_KEY = "ID";

    public PerfTdataGroup findById(String id) {
        return perfTdataGroupMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfTdataGroup entity) {
        insert(perfTdataGroupMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfTdataGroup entity) {
        update(perfTdataGroupMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfTdataGroupMapper.deleteById(TABLE_NAME, id);
    }

    public List<PerfTdataGroup> findByTdataId(String tdataId) {
        return perfTdataGroupMapper.findByTdataId(tdataId);
    }

    public PerfTdataGroup findByTdataAndGroup(String tdataId, String groupId) {
        return perfTdataGroupMapper.findByTdataAndGroup(tdataId, groupId);
    }

    public int deleteByTdataId(String tdataId) {
        return perfTdataGroupMapper.deleteByTdataId(tdataId);
    }

    public int deleteByGroupId(String groupId) {
        return perfTdataGroupMapper.deleteByGroupId(groupId);
    }

    public int deleteByProjectId(String projectId) {
        return perfTdataGroupMapper.deleteByProjectId(projectId);
    }
}
