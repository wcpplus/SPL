package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * HR 驾驶舱聚合（POST /api/portal/hr/summary 出参）。
 * 只含计数与必要标题，不含全员明细/人名清单。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalHrSummaryDto {

    private PortalKpiDto kpi;
    /** 近 6 月入/离职趋势 */
    private PortalMonthlyTrendDto monthlyTrend;
    /** 生命周期 5 节点 */
    private List<PortalLifecycleStageDto> lifecycle;
    /** 人员结构环图 */
    private PortalSeriesStructureDto seriesStructure;
    /** 今日 HR 待办分组（启用流程动态组 + 其他流程/合同到期/绩效考核三个固定兜底组） */
    private List<PortalTodoGroupDto> todoGroups;
    /** 本月人事变动四格 */
    private PortalMonthlyChangesDto monthlyChanges;
    /** 合同 30 天最近到期日 */
    private PortalContractRemindDto contractRemind;
    /** 性别分布（在职员工；档案模板未配置性别字段时为 null，前端隐藏卡片） */
    private List<PortalDistItemDto> genderDist;
    /** 学历分布（在职员工；档案模板未配置学历字段时为 null，前端隐藏卡片） */
    private List<PortalDistItemDto> educationDist;
}
