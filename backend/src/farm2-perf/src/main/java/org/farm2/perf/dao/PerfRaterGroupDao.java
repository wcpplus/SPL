package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

/**
 * 360评价人组（P4-F1）
 *
 * @author farm2-perf
 */
@Repository
public class PerfRaterGroupDao extends SuperDao {
    @Autowired
    private PerfRaterGroupMapper perfRaterGroupMapper;
    private static String TABLE_NAME = "PERF_RATER_GROUP";
    private static String PRIMARY_KEY = "ID";

    public PerfRaterGroup findById(String id) {
        return perfRaterGroupMapper.findById(TABLE_NAME, id);
    }

    public void insert(PerfRaterGroup entity) {
        insert(perfRaterGroupMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfRaterGroup entity) {
        update(perfRaterGroupMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfRaterGroupMapper.deleteById(TABLE_NAME, id);
    }

    /** 项目内全部有效组（按位次） */
    public List<PerfRaterGroup> findByProject(String projectId) {
        return perfRaterGroupMapper.findByProject(projectId);
    }

    /** 同项目组名查重 */
    public PerfRaterGroup findByProjectAndName(String projectId, String name) {
        return perfRaterGroupMapper.findByProjectAndName(projectId, name);
    }

    /** 显式清空最少有效票/评价人数（通用 update 跳过 null 列） */
    public void clearRaters(String id, boolean minCleared, boolean countCleared) {
        if (minCleared) {
            perfRaterGroupMapper.clearMinrater(id);
        }
        if (countCleared) {
            perfRaterGroupMapper.clearRatercount(id);
        }
    }

    /** 按 ID 批量查有效组 */
    public List<PerfRaterGroup> findEnabledByIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return perfRaterGroupMapper.findEnabledByIds(ids);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfRaterGroupMapper, query,
                generateSelectFields(PerfRaterGroup.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public int countData(DataQuery query) {
        return countData(perfRaterGroupMapper, query, addAlias(TABLE_NAME, "A"));
    }
}
