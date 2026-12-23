package org.farm2.service.portal.service;

import org.farm2.flow.dto.PortalFlowPageQuery;
import org.farm2.service.portal.dto.PageResultDto;
import org.farm2.service.portal.dto.PortalInitChecklistDto;
import org.farm2.service.portal.dto.PortalContractQueryDto;
import org.farm2.service.portal.dto.PortalContractRowDto;
import org.farm2.service.portal.dto.PortalInstanceRowDto;
import org.farm2.service.portal.dto.PortalPerfCycleQueryDto;
import org.farm2.service.portal.dto.PortalPerfCycleRowDto;
import org.farm2.service.portal.dto.PortalPerfStageDto;
import org.farm2.service.portal.dto.PortalRosterQueryDto;
import org.farm2.service.portal.dto.PortalRosterRowDto;
import org.farm2.service.portal.dto.PortalHrSummaryDto;
import org.farm2.service.portal.dto.PortalTargetTreeDto;
import org.farm2.service.portal.dto.PortalTodoRowDto;

import java.util.List;

/**
 * HR 驾驶舱聚合（PORTAL_HR 应用组菜单门控在 Controller）。
 * 只装配计数与必要标题/列表行，列表口径与徽章计数同源。
 *
 * @author SPL
 */
public interface PortalHrService {

    PortalHrSummaryDto buildSummary();

    /** 人员列表弹窗（员工管理共源；preset 本月入/离职预置） */
    PageResultDto<PortalRosterRowDto> pageRoster(PortalRosterQueryDto query);

    /** 全员待办任务列表（会签一单多行） */
    PageResultDto<PortalTodoRowDto> pageTodos(PortalFlowPageQuery query);

    /** 在途实例列表（去重实例，与徽章计数同值） */
    PageResultDto<PortalInstanceRowDto> pageInstances(PortalFlowPageQuery query);

    /** 合同到期列表弹窗（台账共源 EXPIRE_STATUS 2/3 档；固定在职口径，与合同徽章同源） */
    PageResultDto<PortalContractRowDto> pageContracts(PortalContractQueryDto query);

    /** 初始化清单（v0.21 首次登录引导：机构/岗位/员工/汇报关系/模板包五项检测） */
    PortalInitChecklistDto buildInitChecklist();

    /** P6-4 E3：绩效阶段分布六档（按周期数；排除待启动/已停止/已归档），环图数据源 */
    List<PortalPerfStageDto> buildPerfStage();

    /** P6-4 E4：进行中周期轻量分页（环图下钻与"绩效考核"待办组共用，口径同 E3） */
    PageResultDto<PortalPerfCycleRowDto> pagePerfCycles(PortalPerfCycleQueryDto query);

    /** 组织目标分解嵌套树（四级目标树全量嵌套；面积口径=目标数量，删除态不下发；图表形态无关） */
    List<PortalTargetTreeDto> buildTargetTree();
}
