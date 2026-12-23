package org.farm2.perf.archive.controller;

import org.farm2.perf.archive.service.PerfCycleArchiveService;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 已发布周期归档：预览与执行共用独立 perfCycle.archive 权限。 */
@RestController
@RequestMapping("/api/perfcycle")
public class PerfCycleArchiveController {
    private final PerfCycleArchiveService archiveService;

    public PerfCycleArchiveController(PerfCycleArchiveService archiveService) {
        this.archiveService = archiveService;
    }

    /** 只读预览；不返回服务器路径。 */
    @PreAuthorize("@farmAction.has('perfCycle.archive')")
    @GetMapping("/{id}/archive-preview")
    public FarmResponseResult preview(@PathVariable("id") String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, archiveService.preview(id));
    }

    /** 文件完整校验通过后才清在线过程数据；返回包标识和整包摘要，不返回路径。 */
    @PreAuthorize("@farmAction.has('perfCycle.archive')")
    @PostMapping("/{id}/archive")
    public FarmResponseResult archive(@PathVariable("id") String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, archiveService.archive(id));
    }
}
