package org.farm2.hr.service;

import org.farm2.hr.domain.HrPositionRole;

import java.util.List;

/**
 * 岗位-默认角色映射（模块内部使用，不单独暴露 Controller）
 *
 * @author farm2-hr
 */
public interface HrPositionRoleServiceInter {

    /** 岗位当前有效的默认角色映射 */
    public List<HrPositionRole> getByPosition(String positionId);

    /** 批量统计各岗位有效默认角色数（列表页 ROLENUM 用，避免逐行 N+1） */
    public java.util.Map<String, Integer> countByPositions(java.util.Collection<String> positionIds);

    /** 保存映射（全量替换：差量逻辑删 + 差量插入） */
    public void saveMappings(String positionId, List<String> roleIds);

    /** 增量追加映射（只差量插入，不删除任何现有映射；已存在的跳过，幂等） */
    public void addMappings(String positionId, List<String> roleIds);

    /** 级联逻辑删岗位全部映射（删除岗位时同事务调用） */
    public void disableByPosition(String positionId);
}
