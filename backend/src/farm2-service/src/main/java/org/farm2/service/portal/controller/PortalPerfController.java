package org.farm2.service.portal.controller;

import org.farm2.service.portal.dto.PortalPerfCycleQueryDto;
import org.farm2.service.portal.service.PortalPerfService;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 绩效视图驾驶舱（P6-4 第三刀）。门控为应用组菜单 PORTAL_PERF（与前端 containAppMenu 同源，
 * 菜单节点 MENUKEY/ACTIONS 均为 PORTAL_PERF，由 v0.1.2-v0.1.3.sql 播种）；sysadmin 恒通过。
 * 无此门控者前端不渲染切换入口，直连 API 被本注解硬拒。
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/portal/perf")
public class PortalPerfController {

    @Autowired
    private PortalPerfService portalPerfService;

    /**
     * E5：绩效视图汇总（KPI 七计数＋我的待办/周期＋阶段六档），无入参。
     * 只读聚合，不发业务事件/消息。
     */
    @PreAuthorize("@farmAction.has('PORTAL_PERF')")
    @PostMapping("/summary")
    public FarmResponseResult summary() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, portalPerfService.buildSummary());
    }

    /**
     * 进行中周期分页（环图下钻与周期列表卡共用；E4 同内核，门控换 PORTAL_PERF）。
     */
    @PreAuthorize("@farmAction.has('PORTAL_PERF')")
    @PostMapping("/perf-cycles")
    public FarmResponseResult perfCycles(@RequestBody(required = false) PortalPerfCycleQueryDto query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                portalPerfService.pagePerfCycles(query == null ? new PortalPerfCycleQueryDto() : query));
    }
}
