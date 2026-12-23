package org.farm2.perf.controller;

import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dto.interview.*;
import org.farm2.perf.service.PerfInterviewServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * P6-8 单方版：结果tab管理口全部跟121；参与口136/137任一＋记录身份硬校。
 * 点评人确认提交即自动完成；被点评人无参与写口，只读查看走考核结果窗口的点评卡片（126/147）；
 * 管理端只保留添加补齐、查看、重开和删除；更换点评人须先删除再添加。
 */
@RestController
@RequestMapping("/api/perfinterview")
public class PerfInterviewController {

    /** 结果窗他人模式的查看凭据（147，复用分析查看权，不新增点码）；本人模式走注解字面量 perfResult.mine（126） */
    private static final String VIEW_OTHERS_PERMISSION = "perfAnalysis.view";

    private final PerfInterviewServiceInter interviewService;
    private final ActionPermissionFace permissionFace;
    public PerfInterviewController(PerfInterviewServiceInter interviewService,
                                   ActionPermissionFace permissionFace) {
        this.interviewService = interviewService;
        this.permissionFace = permissionFace;
    }

    @PreAuthorize("@farmAction.has('perfInterview.mine','perfInterview.manage')")
    @GetMapping("/participants")
    public FarmResponseResult participants(@RequestParam(required=false) String cycleId,
                                           @RequestParam(required=false) String keyword,
                                           @RequestParam(required=false) Integer page,
                                           @RequestParam(required=false) Integer pagesize) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) interviewService.participants(cycleId, keyword, page, pagesize, currentLogin()));
    }

    @PreAuthorize("@farmAction.has('perfInterview.mine','perfInterview.manage')")
    @GetMapping("/participants/{id}")
    public FarmResponseResult participantDetail(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) interviewService.participantDetail(id, currentLogin()));
    }

    /**
     * P7-2 智能点评素材：仅本条记录点评人可取（服务层再硬校 INTERVIEWERKEY 与未锁定），
     * 返回汇总层+指标最终值的文本素材，不含评价票行；每次拉取写 perf_audit。
     */
    @PreAuthorize("@farmAction.has('perfInterview.mine','perfInterview.manage')")
    @GetMapping("/participants/{id}/ai-material")
    public FarmResponseResult aiMaterial(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) interviewService.aiMaterial(id, currentLogin()));
    }

    /**
     * P7-2 点评人视角考核结果：仅本条记录点评人可取（服务层硬校 INTERVIEWERKEY），
     * 返回剥票行的本场结果+同方案历史，供面谈窗结果依据卡与完整结果观察窗使用。
     */
    @PreAuthorize("@farmAction.has('perfInterview.mine','perfInterview.manage')")
    @GetMapping("/participants/{id}/result")
    public FarmResponseResult interviewResult(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) interviewService.interviewResult(id, currentLogin()));
    }

    @PreAuthorize("@farmAction.has('perfInterview.mine','perfInterview.manage')")
    @PutMapping("/participants/{id}")
    public FarmResponseResult saveParticipant(@PathVariable String id,
                                              @RequestBody PerfInterviewParticipantSaveDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) interviewService.saveParticipant(id, dto, currentLogin()));
    }

    @PreAuthorize("@farmAction.has('perfInterview.mine','perfInterview.manage')")
    @PostMapping("/participants/{id}/sign")
    public FarmResponseResult sign(@PathVariable String id, @RequestBody PerfInterviewSignDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) interviewService.sign(id, dto, currentLogin()));
    }

    @PreAuthorize("@farmAction.has('perfCalibration.query')")
    @GetMapping("/manage/sheet/{sheetId}")
    public FarmResponseResult manageDetail(@PathVariable String sheetId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) interviewService.manageDetailBySheet(sheetId));
    }

    /**
     * 考核结果窗口·点评面谈卡片只读口：本人持 126 零门槛，他人须 147；
     * 无记录或点评人未提交时 data 为 null，前端不渲染卡片。
     */
    @PreAuthorize("@farmAction.has('perfResult.mine','perfAnalysis.view')")
    @GetMapping("/view/sheet/{sheetId}")
    public FarmResponseResult resultCard(@PathVariable String sheetId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) interviewService.resultCardBySheet(sheetId, currentLogin(),
                        permissionFace.has(VIEW_OTHERS_PERMISSION)));
    }

    @PreAuthorize("@farmAction.has('perfCalibration.query')")
    @PostMapping("/manage/assign")
    public FarmResponseResult assign(@RequestBody PerfInterviewAssignDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) interviewService.assign(dto));
    }

    @PreAuthorize("@farmAction.has('perfCalibration.query')")
    @PostMapping("/manage/{id}/reopen")
    public FarmResponseResult reopen(@PathVariable String id, @RequestBody PerfInterviewReopenDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) interviewService.reopen(id, dto));
    }

    @PreAuthorize("@farmAction.has('perfCalibration.query')")
    @DeleteMapping("/manage/{id}")
    public FarmResponseResult delete(@PathVariable String id, @RequestParam(required=false) String reason) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) interviewService.deleteOne(id, reason));
    }

    @PreAuthorize("@farmAction.has('perfCalibration.query')")
    @PostMapping("/manage/batch-delete")
    public FarmResponseResult batchDelete(@RequestBody PerfInterviewBatchDeleteDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) interviewService.deleteBatch(dto));
    }

    private static String currentLogin() {
        String login = FarmUserContextLoader.getCurrentUserKey();
        if (login == null || login.isBlank()) throw new RuntimeException("登录状态已失效，请重新登录");
        return login.trim();
    }
}
