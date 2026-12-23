package org.farm2.service.portal.controller;

import org.farm2.flow.dto.PortalFlowPageQuery;
import org.farm2.service.portal.dto.PortalContractQueryDto;
import org.farm2.service.portal.dto.PortalPerfCycleQueryDto;
import org.farm2.service.portal.dto.PortalRosterQueryDto;
import org.farm2.service.portal.service.PortalHrService;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * HR 门户驾驶舱聚合。门控为应用组菜单 PORTAL_HR（与前端 containAppMenu 同源，
 * 菜单节点 ACTIONS 须挂 PORTAL_HR，见 F2 方案 §4.5）；sysadmin 恒通过。
 * 列表只返弹窗所需行字段，口径与驾驶舱徽章计数同源。
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/portal/hr")
public class PortalHrController {

    @Autowired
    private PortalHrService portalHrService;

    /** HR 驾驶舱汇总（KPI/生命周期/环图/趋势/待办四分组/合同提醒），无入参 */
    @PreAuthorize("@farmAction.has('PORTAL_HR')")
    @PostMapping("/summary")
    public FarmResponseResult summary() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, portalHrService.buildSummary());
    }

    /** 人员列表弹窗（hrStatus/preset/keyword 分页；员工管理共源查询） */
    @PreAuthorize("@farmAction.has('PORTAL_HR')")
    @PostMapping("/roster")
    public FarmResponseResult roster(@RequestBody(required = false) PortalRosterQueryDto query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                portalHrService.pageRoster(query == null ? new PortalRosterQueryDto() : query));
    }

    /** 全员待办任务列表（按业务类型；会签一单多行） */
    @PreAuthorize("@farmAction.has('PORTAL_HR')")
    @PostMapping("/todos")
    public FarmResponseResult todos(@RequestBody PortalFlowPageQuery query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, portalHrService.pageTodos(query));
    }

    /** 在途实例列表（去重实例，与待办组徽章计数同值） */
    @PreAuthorize("@farmAction.has('PORTAL_HR')")
    @PostMapping("/instances")
    public FarmResponseResult instances(@RequestBody PortalFlowPageQuery query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, portalHrService.pageInstances(query));
    }

    /** 合同到期列表弹窗（台账共源 EXPIRE_STATUS 2/3 档；固定在职口径，与合同徽章同源） */
    @PreAuthorize("@farmAction.has('PORTAL_HR')")
    @PostMapping("/contracts")
    public FarmResponseResult contracts(@RequestBody(required = false) PortalContractQueryDto query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                portalHrService.pageContracts(query == null ? new PortalContractQueryDto() : query));
    }

    /** 初始化清单（v0.21 首次登录引导：机构/岗位/员工/汇报关系/模板包五项检测，无入参） */
    @PreAuthorize("@farmAction.has('PORTAL_HR')")
    @PostMapping("/initChecklist")
    public FarmResponseResult initChecklist() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, portalHrService.buildInitChecklist());
    }

    /**
     * P6-4 E3：绩效阶段分布六档（按周期数；排除待启动/已停止/已归档），环图数据源。无入参。
     */
    @PreAuthorize("@farmAction.has('PORTAL_HR')")
    @PostMapping("/perf-stage")
    public FarmResponseResult perfStage() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, portalHrService.buildPerfStage());
    }

    /**
     * P6-4 E4：进行中周期轻量分页（环图图例下钻与"绩效考核"待办组共用；同 E3 六档口径）。
     */
    @PreAuthorize("@farmAction.has('PORTAL_HR')")
    @PostMapping("/perf-cycles")
    public FarmResponseResult perfCycles(@RequestBody(required = false) PortalPerfCycleQueryDto query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                portalHrService.pagePerfCycles(query == null ? new PortalPerfCycleQueryDto() : query));
    }

    /**
     * 组织目标分解嵌套树（四级目标树全量嵌套；面积口径=目标数量，删除态不下发；无入参；图表形态无关）。
     */
    @PreAuthorize("@farmAction.has('PORTAL_HR')")
    @PostMapping("/target-tree")
    public FarmResponseResult targetTree() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                portalHrService.buildTargetTree());
    }
}
