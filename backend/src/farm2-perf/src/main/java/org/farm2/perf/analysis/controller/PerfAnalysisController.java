package org.farm2.perf.analysis.controller;

import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.analysis.dto.PerfAnalysisDrillQuery;
import org.farm2.perf.analysis.service.PerfAnalysisServiceInter;
import org.farm2.perf.service.PerfResultServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** P6-3 分析三视图：独立只读权限，所有端点再次校验 perfAnalysis.view。 */
@RestController
@RequestMapping("/api/perfanal")
public class PerfAnalysisController {

    /** 人员历史端点的他人查看凭据（复用 P6-3 报表查看权，不新增权限点） */
    private static final String VIEW_PERMISSION = "perfAnalysis.view";

    private final PerfAnalysisServiceInter analysisService;
    private final ActionPermissionFace permissionFace;
    private final PerfResultServiceInter resultService;

    public PerfAnalysisController(PerfAnalysisServiceInter analysisService,
                                  ActionPermissionFace permissionFace,
                                  PerfResultServiceInter resultService) {
        this.analysisService = analysisService;
        this.permissionFace = permissionFace;
        this.resultService = resultService;
    }

    @PreAuthorize("@farmAction.has('perfAnalysis.view')")
    @GetMapping("/cycle/{cycleId}/overview")
    public FarmResponseResult overview(@PathVariable String cycleId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) analysisService.overview(cycleId));
    }

    @PreAuthorize("@farmAction.has('perfAnalysis.view')")
    @GetMapping("/cycle/{cycleId}/distribution")
    public FarmResponseResult distribution(@PathVariable String cycleId,
                                           @RequestParam(required = false) String segmentKey) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) analysisService.distribution(cycleId, segmentKey));
    }

    @PreAuthorize("@farmAction.has('perfAnalysis.view')")
    @GetMapping("/cycle/{cycleId}/calibration")
    public FarmResponseResult adjustment(@PathVariable String cycleId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) analysisService.adjustment(cycleId));
    }

    @PreAuthorize("@farmAction.has('perfAnalysis.view')")
    @GetMapping("/cycle/{cycleId}/trend")
    public FarmResponseResult trend(@PathVariable String cycleId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) analysisService.trend(cycleId));
    }

    @PreAuthorize("@farmAction.has('perfAnalysis.view')")
    @PostMapping("/cycle/{cycleId}/drill/query")
    public FarmResponseResult queryDrill(@PathVariable String cycleId,
                                         @RequestBody PerfAnalysisDrillQuery query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) analysisService.queryDrill(cycleId, query));
    }

    /**
     * 人员历次考核结果（用户详情「绩效考核」tab，按考核方案分组）。
     * 不加方法级权限注解：本人查询零门槛；查他人由服务层按 perfAnalysis.view 硬闸，
     * 前端 tab 显隐同尺（本人恒显，他人仅持权可见）。
     */
    @GetMapping("/person/history")
    public FarmResponseResult personHistory(@RequestParam String loginname) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String currentLogin = user == null ? null : user.getLoginname();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) analysisService.personHistory(loginname, currentLogin,
                        permissionFace.has(VIEW_PERMISSION)));
    }

    /**
     * 按考核表 ID 查看他人完整结果（钻取人员明细→姓名链接的结果窗）。
     * 与 /api/perfresult/mine 同算法同白名单，仅去掉"必须本人"属主条；横向越权由本端点的 147 权限拦。
     */
    @PreAuthorize("@farmAction.has('perfAnalysis.view')")
    @GetMapping("/sheet/result")
    public FarmResponseResult sheetResult(@RequestParam String sheetId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) resultService.viewBySheetId(sheetId));
    }

    /**
     * 按考核表取该人员同方案下的历次走势（他人结果窗折线图），结构与 /api/perfresult/history 同构。
     * 只在分析钻取场景（持 147）调用；含已归档周期。
     */
    @PreAuthorize("@farmAction.has('perfAnalysis.view')")
    @GetMapping("/sheet/history")
    public FarmResponseResult sheetHistory(@RequestParam String sheetId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) analysisService.sheetHistory(sheetId));
    }
}
