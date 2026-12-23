package org.farm2.perf.treview.controller;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.service.PerfTreviewDrillServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人才盘点结果依据钻取（P6-1 第三刀，独立只读点码 146）。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perftreview/drill")
public class PerfTreviewDrillController {

    private final PerfTreviewDrillServiceInter drillService;

    public PerfTreviewDrillController(PerfTreviewDrillServiceInter drillService) {
        this.drillService = drillService;
    }

    /** 24. 窄白名单得分树；cycleId/sheetId 由服务端按绑定轴与名单成员推导 */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.DRILL + "')")
    @GetMapping("/sheet")
    public FarmResponseResult sheet(@RequestParam String treviewId,
                                    @RequestParam String memberKey,
                                    @RequestParam String axis) {
        String login = FarmUserContextLoader.getCurrentUserKey();
        if (login == null || login.isBlank()) {
            throw new RuntimeException("登录状态已失效，请重新登录");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) drillService.sheet(treviewId, memberKey, axis, login.trim()));
    }
}
