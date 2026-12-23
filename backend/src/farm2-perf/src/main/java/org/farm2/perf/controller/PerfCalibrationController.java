package org.farm2.perf.controller;

import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.service.PerfCalibrationServiceInter;
import org.farm2.perf.service.impl.PerfAttachmentService;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.RestController;

/** P5 校准域。R1b 提供评价收口护栏与正式基线，校准预览/提交在 R1c 开放。 */
@RestController
@RequestMapping("/api/perfcalibration")
public class PerfCalibrationController {

    private final PerfCalibrationServiceInter calibrationService;
    private final PerfAttachmentService attachmentService;

    public PerfCalibrationController(PerfCalibrationServiceInter calibrationService,
                                     PerfAttachmentService attachmentService) {
        this.calibrationService = calibrationService;
        this.attachmentService = attachmentService;
    }

    @PreAuthorize("@farmAction.has('perfCalibration.query')")
    @GetMapping("/cycle/{cycleId}/guard")
    public FarmResponseResult guard(@PathVariable String cycleId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) calibrationService.guard(cycleId));
    }

    @PreAuthorize("@farmAction.has('perfCalibration.edit')")
    @PostMapping("/cycle/{cycleId}/enter")
    public FarmResponseResult enter(@PathVariable String cycleId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) calibrationService.enter(cycleId));
    }

    /** 校准附件先存临时文件；预览不注册，正式提交才由 Writer 平衡业务归属。 */
    @PreAuthorize("@farmAction.has('perfCalibration.edit')")
    @PostMapping("/attachment/upload")
    public FarmResponseResult upload(@RequestParam("file") MultipartFile file,
                                     @RequestParam(value = "exNames", required = false) String exNames) {
        AttachmentView view = attachmentService.upload(file, exNames);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, view);
    }

    @PreAuthorize("@farmAction.has('perfCalibration.query')")
    @GetMapping("/cycle/{cycleId}/sheets")
    public FarmResponseResult sheets(@PathVariable String cycleId,
                                     @RequestParam(required = false) String orgId,
                                     @RequestParam(required = false) String grade,
                                     @RequestParam(required = false) String keyword) {
        org.farm2.perf.dto.publicity.PerfPublicityFilter filter =
                new org.farm2.perf.dto.publicity.PerfPublicityFilter();
        filter.setOrgId(orgId);
        filter.setGrade(grade);
        filter.setKeyword(keyword);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) calibrationService.sheets(cycleId, filter));
    }

    @PreAuthorize("@farmAction.has('perfCalibration.query')")
    @GetMapping("/sheet/{sheetId}")
    public FarmResponseResult sheet(@PathVariable String sheetId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) calibrationService.sheet(sheetId));
    }

    @PreAuthorize("@farmAction.has('perfCalibration.edit')")
    @PostMapping("/preview")
    public FarmResponseResult preview(@RequestBody PerfCalibrationRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) calibrationService.preview(request));
    }

    @PreAuthorize("@farmAction.has('perfCalibration.edit')")
    @PostMapping("/submit")
    public FarmResponseResult submit(@RequestBody PerfCalibrationRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) calibrationService.submit(request));
    }

    @PreAuthorize("@farmAction.has('perfCalibration.query')")
    @GetMapping("/sheet/{sheetId}/versions")
    public FarmResponseResult versions(@PathVariable String sheetId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) calibrationService.versions(sheetId));
    }

    @PreAuthorize("@farmAction.has('perfCalibration.query')")
    @GetMapping("/version/{versionId}")
    public FarmResponseResult version(@PathVariable String versionId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) calibrationService.version(versionId));
    }

    /**
     * 拍板方案 A：完成校准同事务自动开始公示，故操作者需同时具备完成校准（123）
     * 与公示管理（124）两个点码；超管默认全权限，普通角色在角色管理勾选两项即可。
     */
    @PreAuthorize("@farmAction.has('perfCalibration.complete') and @farmAction.has('perfPublic.manage')")
    @PostMapping("/cycle/{cycleId}/complete")
    public FarmResponseResult complete(@PathVariable String cycleId) {
        calibrationService.complete(cycleId);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }
}
