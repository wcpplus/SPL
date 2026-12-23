package org.farm2.perf.controller;

import org.farm2.perf.dto.publicity.PerfPublicSaveRequest;
import org.farm2.perf.dto.publicity.PerfPublicSearchQuery;
import org.farm2.perf.service.PerfPublicServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * P5 对外公示域，基础路径 /api/perfpublic。
 * 管理端候选筛选与勾选工作台合并在校准 sheets 接口（考核结果页签，121 点码查看+124 点码写）；
 * 本控制器只保留开始公示、名单全量保存与「绩效公示」跨周期六字段分页查询。
 * 本人完整结果走独立 /api/perfresult（R2c）。
 */
@RestController
@RequestMapping("/api/perfpublic")
public class PerfPublicController {

    private final PerfPublicServiceInter publicService;

    public PerfPublicController(PerfPublicServiceInter publicService) {
        this.publicService = publicService;
    }

    @PreAuthorize("@farmAction.has('perfPublic.manage')")
    @PostMapping("/admin/{cycleId}/start")
    public FarmResponseResult start(@PathVariable String cycleId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) publicService.start(cycleId));
    }

    /** 全量保存勾选名单；请求体只含 sheetId，人员/机构快照由服务端从考核表解析。 */
    @PreAuthorize("@farmAction.has('perfPublic.manage')")
    @PutMapping("/admin/{cycleId}")
    public FarmResponseResult save(@PathVariable String cycleId,
                                   @RequestBody PerfPublicSaveRequest request) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) publicService.save(cycleId, request == null ? null : request.getSheetIds()));
    }

    /** 绩效公示独立菜单：跨周期、统一筛选分页，CSTATE=6/7 + 各周期花名册闸落在查询内。 */
    @PreAuthorize("@farmAction.has('perfPublic.view')")
    @PostMapping("/list")
    public FarmResponseResult list(@RequestBody(required = false) PerfPublicSearchQuery query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) publicService.search(query));
    }
}
