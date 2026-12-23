package org.farm2.service.portal.controller;

import org.farm2.service.portal.service.PortalMeService;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 员工自助门户聚合。登录即可；零入参，服务端强制取当前登录人收口，
 * 不接受任何他人标识。
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/portal/me")
public class PortalMeController {

    @Autowired
    private PortalMeService portalMeService;

    /** 员工头卡/三砖/档案完成度/当前合同，无入参 */
    @PreAuthorize("@farmAction.has('SYS.login')")
    @PostMapping("/summary")
    public FarmResponseResult summary() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, portalMeService.buildSummary());
    }

    /**
     * P6-4 E1：绩效待办（待我确认/待我复核/待我评价计数＋直达开窗条目）。
     * 零入参强制本人；只读聚合，不发业务事件/消息。
     */
    @PreAuthorize("@farmAction.has('SYS.login')")
    @PostMapping("/perf-todos")
    public FarmResponseResult perfTodos() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, portalMeService.buildPerfTodos());
    }

    /**
     * P6-4 E2：我的绩效周期列表（非归档，含五入口/公示布尔标志）。
     * 零入参强制本人；入口规则后端单点下发，前端不推断周期阶段。
     */
    @PreAuthorize("@farmAction.has('SYS.login')")
    @PostMapping("/perf-cycles")
    public FarmResponseResult perfCycles() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, portalMeService.buildMyPerfCycles());
    }
}
