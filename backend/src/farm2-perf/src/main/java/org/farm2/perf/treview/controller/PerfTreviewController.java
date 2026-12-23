package org.farm2.perf.treview.controller;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dto.TreviewCopyDto;
import org.farm2.perf.treview.dto.TreviewIdDto;
import org.farm2.perf.treview.dto.TreviewSaveDto;
import org.farm2.perf.treview.service.PerfTreviewServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 人才盘点项目端点（P6-1 第一刀）：建档/配置/作废/周期下拉/生成矩阵/矩阵视图/复制。
 * 点码 perftreview.query（只读）、perftreview.edit（写）；行级属主校验在服务层。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perftreview")
public class PerfTreviewController {

    private final PerfTreviewServiceInter treviewService;

    public PerfTreviewController(PerfTreviewServiceInter treviewService) {
        this.treviewService = treviewService;
    }

    /** 1. 项目分页 */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.QUERY + "')")
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        DataResult result = treviewService.search(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /** 2. 项目详情（含轴配置 JSON 原文） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.QUERY + "')")
    @GetMapping("/{id}")
    public FarmResponseResult detail(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) treviewService.detail(id));
    }

    /** 3. 建档（草稿态），返回新项目 ID */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.EDIT + "')")
    @PostMapping("/add")
    public FarmResponseResult add(@RequestBody TreviewSaveDto dto) {
        String id = treviewService.add(dto, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) id);
    }

    /** 4. 编辑（态0全改、态1仅绑定档名；项目级乐观锁） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.EDIT + "')")
    @PutMapping("/edit")
    public FarmResponseResult edit(@RequestBody TreviewSaveDto dto) {
        treviewService.edit(dto, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) "ok");
    }

    /** 5. 作废 */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.EDIT + "')")
    @PostMapping("/void")
    public FarmResponseResult voidProject(@RequestBody TreviewIdDto dto) {
        treviewService.voidProject(dto.getTreviewId(), currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) "ok");
    }

    /** 6. 已发布定档周期下拉 */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.QUERY + "')")
    @PostMapping("/cycle/options")
    public FarmResponseResult cycleOptions() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) treviewService.cycleOptions());
    }

    /** 6b. 周期等次字典（轴快捷生成数据源） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.QUERY + "')")
    @PostMapping("/cycle/grades")
    public FarmResponseResult cycleGrades(@RequestBody org.farm2.perf.treview.dto.TreviewIdDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) treviewService.cycleGrades(dto.getTreviewId()));
    }

    /** 6c. 周期选择弹窗后台分页（关键字/项目/分类子树过滤） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.QUERY + "')")
    @PostMapping("/cycle/page")
    public FarmResponseResult cyclePage(@RequestBody org.farm2.perf.treview.dto.CyclePageDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) treviewService.cyclePage(dto));
    }

    /** 11. 生成矩阵（草稿→盘点中，锁轴结构，自动落格） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.EDIT + "')")
    @PostMapping("/generate")
    public FarmResponseResult generate(@RequestBody TreviewIdDto dto) {
        treviewService.generate(dto.getTreviewId(), currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) "ok");
    }

    /** 12. 矩阵全量视图 */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.QUERY + "')")
    @GetMapping("/matrix/{id}")
    public FarmResponseResult matrix(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) treviewService.matrix(id));
    }

    /** 25. 缺口/缺数清单（第三刀，只读，复用矩阵同一数据口径） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.QUERY + "')")
    @GetMapping("/matrix/gaps")
    public FarmResponseResult gaps(@RequestParam String treviewId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) treviewService.gaps(treviewId));
    }

    /** 16. 定稿（盘点中→已定稿，整体只读） */
    @PreAuthorize("@farmAction.has('perftreview.finalize')")
    @PostMapping("/finalize")
    public FarmResponseResult finalize(@RequestBody TreviewIdDto dto) {
        treviewService.finalizeProject(dto.getTreviewId(), currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) "ok");
    }

    /** 17. 定稿退回（已定稿→盘点中，不解锁名单） */
    @PreAuthorize("@farmAction.has('perftreview.finalize')")
    @PostMapping("/reopen")
    public FarmResponseResult reopen(@RequestBody TreviewIdDto dto) {
        treviewService.reopenProject(dto.getTreviewId(), currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) "ok");
    }

    /** 27. 批量物理删除作废项目（仅 TSTATE=9，级联清关联表） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.EDIT + "')")
    @PostMapping("/batch-purge")
    public FarmResponseResult batchPurge(@RequestBody java.util.List<String> ids) {
        treviewService.batchPurge(ids, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) "ok");
    }

    /** 26. 项目复制（含规则与全部在名单成员，不带格位/标签/留痕） */
    @PreAuthorize("@farmAction.has('" + PerfTreviewConstants.Perm.EDIT + "')")
    @PostMapping("/copy")
    public FarmResponseResult copy(@RequestBody TreviewCopyDto dto) {
        String id = treviewService.copy(dto, currentLogin());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) id);
    }

    private static String currentLogin() {
        String login = FarmUserContextLoader.getCurrentUserKey();
        if (login == null || login.isBlank()) {
            throw new RuntimeException("登录状态已失效，请重新登录");
        }
        return login.trim();
    }
}
