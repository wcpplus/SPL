package org.farm2.perf.service;

import org.farm2.perf.domain.PerfTarget;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 战略目标
 *
 * @author farm2-perf
 */
public interface PerfTargetServiceInter {

    public PerfTarget insertPerfTargetEntity(PerfTarget entity);

    /** 编辑（reason=变更原因，触版本字段变更时必填） */
    public PerfTarget editPerfTargetEntity(PerfTarget entity, String reason);

    public void delPerfTarget(String id);

    public PerfTarget getPerfTargetById(String id);

    public List<PerfTarget> getPerfTargets(DataQuery query);

    public DataResult searchPerfTarget(DataQuery query);

    public int getPerfTargetNum(DataQuery query);

    public int getNum(DataQuery query);

    /** 目标地图/选择器数据：未删除目标全量（SORTCODE 升序） */
    public List<PerfTarget> getMapTargets();

    /*[tree：树形结构使用]*/
    public void moveTreeNode(List<String> sourceIds, String targetId);

    /*[tree：树形结构使用]*/
    public void doSort(String id, String parentId, Integer sort);

    /*[tree：树形结构使用]*/
    public void autoSort(List<String> ids);
}
