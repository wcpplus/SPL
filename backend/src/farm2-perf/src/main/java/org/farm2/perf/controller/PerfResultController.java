package org.farm2.perf.controller;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.service.PerfResultServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * P5 本人结果域，基础路径 /api/perfresult（R2c）。
 * 登录名只从安全上下文取，不接受请求参数指定他人。
 */
@RestController
@RequestMapping("/api/perfresult")
public class PerfResultController {

    private final PerfResultServiceInter resultService;

    public PerfResultController(PerfResultServiceInter resultService) {
        this.resultService = resultService;
    }

    /** 本人完整结果与算分依据：CSTATE=6/7 + OBJKEY 硬条，白名单 DTO。 */
    @PreAuthorize("@farmAction.has('perfResult.mine')")
    @GetMapping("/mine")
    public FarmResponseResult mine(@RequestParam String cycleId) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String login = user == null ? null : user.getLoginname();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) resultService.mine(cycleId, login));
    }

    /**
     * 本人历次考核结果序列（结果窗折线图）：无参，登录名只取安全上下文，
     * 只回 CSTATE=6/7 且本人考核表的已落库成绩，含已归档周期。
     */
    @PreAuthorize("@farmAction.has('perfResult.history')")
    @GetMapping("/history")
    public FarmResponseResult history() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String login = user == null ? null : user.getLoginname();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) resultService.history(login));
    }
}
