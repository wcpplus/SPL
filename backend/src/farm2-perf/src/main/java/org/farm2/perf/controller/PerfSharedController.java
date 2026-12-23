package org.farm2.perf.controller;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dto.SharedSaveDto;
import org.farm2.perf.dto.SharedViewDto;
import org.farm2.perf.service.PerfSharedServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 共评组运行时共填面（F7-S3，菜单 029 我的评价/028 管理列表）。
 * 四端点（点码 117~120）：
 * <ul>
 *   <li>GET /{etaskId}/view 共填视图（117 perfShared.mine，授 ROLE-EMP，服务层属主硬条）；</li>
 *   <li>POST /{etaskId}/save 共填保存（118 perfShared.save，授 ROLE-EMP，不改任务态）；</li>
 *   <li>POST /{etaskId}/submit 共填提交（120 perfShared.submit，授 ROLE-EMP，个人自锁 1→2）；</li>
 *   <li>GET /{etaskId}/admin-view 管理员只读（119 perfShared.adminView，挂 028 不授员工）。</li>
 * </ul>
 * 本类只做 HTTP 胶水：登录人取自线程上下文显式下传，组型断言/共同锁/宇宙校验/审计/重算
 * 全在服务层（单测覆盖）。etaskId 只以路径为准，包体不重复携带。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfshared")
public class PerfSharedController {

    private final PerfSharedServiceInter perfSharedService;

    public PerfSharedController(PerfSharedServiceInter perfSharedService) {
        this.perfSharedService = perfSharedService;
    }

    /** 员工共填视图：当前值/痕迹/宇宙/动态行/窗口任务冻结态；已交/已关态只读可达 */
    @PreAuthorize("@farmAction.has('perfShared.mine')")
    @GetMapping("/{etaskId}/view")
    public FarmResponseResult view(@PathVariable("etaskId") String etaskId) {
        SharedViewDto view = perfSharedService.view(etaskId, currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, view);
    }

    /** 管理员只读视图（点码 119 不授 ROLE-EMP，跳过属主硬条，仍断言组型=4） */
    @PreAuthorize("@farmAction.has('perfShared.adminView')")
    @GetMapping("/{etaskId}/admin-view")
    public FarmResponseResult adminView(@PathVariable("etaskId") String etaskId) {
        SharedViewDto view = perfSharedService.adminView(etaskId);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, view);
    }

    /** 共填保存：共同锁内合并本通道可写槽，不改任务态 */
    @PreAuthorize("@farmAction.has('perfShared.save')")
    @PostMapping("/{etaskId}/save")
    public FarmResponseResult save(@PathVariable("etaskId") String etaskId,
                                   @RequestBody SharedSaveDto dto) {
        perfSharedService.save(etaskId, dto, currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 共填提交：保存+本通道必需槽校验+个人提交自锁 */
    @PreAuthorize("@farmAction.has('perfShared.submit')")
    @PostMapping("/{etaskId}/submit")
    public FarmResponseResult submit(@PathVariable("etaskId") String etaskId,
                                     @RequestBody SharedSaveDto dto) {
        perfSharedService.submit(etaskId, dto, currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    private static String currentLoginname() {
        return FarmUserContextLoader.getCurrentUserKey();
    }
}
