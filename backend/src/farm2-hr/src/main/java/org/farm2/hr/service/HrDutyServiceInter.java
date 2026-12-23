package org.farm2.hr.service;

import org.farm2.hr.domain.HrDuty;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 职务
 *
 * @author farm2-hr
 */
public interface HrDutyServiceInter {

    public HrDuty insertDutyEntity(HrDuty entity);

    public HrDuty editDutyEntity(HrDuty entity);

    /** 逻辑删除（STATE='9'），带引用保护 */
    public void delDuty(String id);

    public HrDuty getDutyById(String id);

    /**
     * 按 ID 批量查职务（排除逻辑删，F2a-1），返回 ID→职务 Map；
     * 缺失/已删 ID 不在 Map 中；null/空入参返空 Map。供绩效 4 型解析批量取职务避免 N+1。
     */
    public java.util.Map<String, HrDuty> findDutiesByIds(java.util.Collection<String> ids);

    public List<HrDuty> getDutyList(DataQuery query);

    public DataResult searchDuty(DataQuery query);

    public int getDutyNum(DataQuery query);

    public int getNum(DataQuery query);
}
