package org.farm2.perf.treview.controller;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dto.TreviewTagSaveDto;
import org.farm2.perf.treview.service.PerfTreviewTagServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人才标签端点（P6-1 第三刀）：贴标结果按项目隔离，定稿/作废后服务端拒写。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perftreview/tag")
public class PerfTreviewTagController {

    private final PerfTreviewTagServiceInter tagService;

    public PerfTreviewTagController(PerfTreviewTagServiceInter tagService) {
        this.tagService = tagService;
    }

    /** 启用人才标签全集：父字典停用即明确拒绝；全量读取，不受通用字典接口 100 条上限影响 */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.QUERY + "')")
    @GetMapping("/options")
    public FarmResponseResult options() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) tagService.options());
    }

    /** 23. 项目有效贴标结果（矩阵色点/筛选、详情展示） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.QUERY + "')")
    @GetMapping("/list")
    public FarmResponseResult list(@RequestParam String treviewId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) tagService.list(treviewId));
    }

    /** 22. 某成员标签全量保存（新增/撤销同事务，TAG 留痕） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.CALIBRATE + "')")
    @PostMapping("/save")
    public FarmResponseResult save(@RequestBody TreviewTagSaveDto dto) {
        String login = FarmUserContextLoader.getCurrentUserKey();
        if (login == null || login.isBlank()) {
            throw new RuntimeException("登录状态已失效，请重新登录");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) tagService.save(dto, login.trim()));
    }
}
