package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 引用组引用项目行（物理删除，同 perf_group 口径）。
 *
 * @author farm2-perf
 */
@Repository
public class PerfGroupRefprojectDao extends SuperDao {

    @Autowired
    private PerfGroupRefprojectMapper mapper;
    private static final String TABLE_NAME = "PERF_GROUP_REFPROJECT";
    private static final String PRIMARY_KEY = "ID";

    public PerfGroupRefproject findById(String id) {
        return mapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfGroupRefproject entity) {
        insert(mapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfGroupRefproject entity) {
        update(mapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        mapper.deleteById(TABLE_NAME, id);
    }

    /** 删项目级联 */
    public void deleteByProjectId(String projectId) {
        mapper.deleteByProjectId(projectId);
    }

    /** 删组级联：物理删除该引用组的全部引用行 */
    public int deleteByGroupId(String groupId) {
        return mapper.deleteByGroupId(groupId);
    }

    /** 清空权重（通用 update 跳过 null 列，清空走专用 SET NULL） */
    public void clearWeight(String id) {
        mapper.clearWeight(id);
    }

    public List<PerfGroupRefproject> findByGroup(String groupId) {
        return mapper.findByGroup(groupId);
    }

    public List<PerfGroupRefproject> findAllByProject(String projectId) {
        return mapper.findAllByProject(projectId);
    }

    public List<String> findRefTargets(String ownerProjectId) {
        return mapper.findRefTargets(ownerProjectId);
    }

    /** 引用了指定项目的引用方项目名（删项目拦截） */
    public List<String> findReferencingProjectNames(String refProjectId) {
        return mapper.findReferencingProjectNames(refProjectId);
    }

    public int countDuplicate(String groupId, String refProjectId) {
        return mapper.countDuplicate(groupId, refProjectId);
    }
}
