package org.farm2.perf.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 评分单元（F3：/design 挂树、同组位次重排、删项目级联）
 *
 * @author farm2-perf
 */
@Repository
public class PerfEunitDao extends SuperDao {
    @Autowired
    private PerfEunitMapper perfEunitMapper;
    private static String TABLE_NAME = "PERF_EUNIT";
    private static String PRIMARY_KEY = "ID";

    public PerfEunit findById(String id) {
        return perfEunitMapper.findById(TABLE_NAME, id);
    }

    /** F3-2a M3：批量取评分单元（/mine 富化单元名），空集合短路免非法 IN () */
    public List<PerfEunit> findByIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return perfEunitMapper.findByIds(ids);
    }

    public void insert(PerfEunit entity) {
        insert(perfEunitMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(PerfEunit entity) {
        update(perfEunitMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        perfEunitMapper.deleteById(TABLE_NAME, id);
    }

    public List<PerfEunit> findAllByProject(String projectId) {
        return perfEunitMapper.findAllByProject(projectId);
    }

    public List<PerfEunit> findByGroup(String groupId) {
        return perfEunitMapper.findByGroup(groupId);
    }

    public PerfEunit findByProjectAndUnitKey(String projectId, String unitKey) {
        return perfEunitMapper.findByProjectAndUnitKey(projectId, unitKey);
    }

    /**删组级联：物理删除组内全部单元*/
    public int deleteByGroupId(String groupId) {
        return perfEunitMapper.deleteByGroupId(groupId);
    }

    public void clearShowunits(String id) {
        perfEunitMapper.clearShowunits(id);
    }

    /** 显式清空单元权重 */
    public void clearWeight(String id) {
        perfEunitMapper.clearWeight(id);
    }

    /** 显式清空字段级共填（删挂接清理后空对象归 NULL，F4b） */
    public void clearRatablejson(String id) {
        perfEunitMapper.clearRatablejson(id);
    }

    /** 单列更新字段级共填（删挂接清理专用，F4b/P2-22） */
    public void updateRatablejson(String id, String json) {
        perfEunitMapper.updateRatablejson(id, json);
    }

    /** 显式清空指标汇总公式（P4-F0：ITEMAGG 切回枚举时） */
    public void clearFormulaitem(String id) {
        perfEunitMapper.clearFormulaitem(id);
    }

    /** 显式清空回显字段配置（P4-echo：通用 update 跳过 null） */
    public void clearShowvaluejson(String id) {
        perfEunitMapper.clearShowvaluejson(id);
    }

    /** 显式清空评价窗口（F2c-1：通用 update 跳过 null） */
    public void clearWindjson(String id) {
        perfEunitMapper.clearWindjson(id);
    }

    public int deleteByProjectId(String projectId) {
        return perfEunitMapper.deleteByProjectId(projectId);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(perfEunitMapper, query,
                generateSelectFields(PerfEunit.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
    }
}
