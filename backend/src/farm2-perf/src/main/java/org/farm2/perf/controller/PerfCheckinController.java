package org.farm2.perf.controller;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dto.process.CheckinSaveDto;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfCheckinServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 过程沟通（check-in）HTTP 面（F4，D-86 纯员工本人自助 + 评分窗只读通道）。
 * 6 端点：mine/view/list 三条读路径分属三个点码（员工自助/评价人只读/管理员查询），
 * POST/PUT/DELETE 三个写路径仅本人考核表+创建人可用，属主硬条与写门禁全在服务层。
 * 本类只做 HTTP 胶水：登录人取自线程上下文显式下传，不写业务分支。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfcheckin")
public class PerfCheckinController {

    private final PerfCheckinServiceInter perfCheckinService;

    public PerfCheckinController(PerfCheckinServiceInter perfCheckinService) {
        this.perfCheckinService = perfCheckinService;
    }

    /** 员工查本人考核表的过程沟通时间线（服务层强制 sheet.OBJKEY=登录人） */
    @PreAuthorize("@farmAction.has('perfCheckin.mine')")
    @GetMapping("/mine")
    public FarmResponseResult mine(@RequestParam("sheetId") String sheetId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfCheckinService.listMine(sheetId, currentLoginname()));
    }

    /** 评分窗只读通道：实名评价任务的评价人可查，匿名任务服务层硬拒 */
    @PreAuthorize("@farmAction.has('perfCheckin.view')")
    @GetMapping("/view")
    public FarmResponseResult view(@RequestParam("etaskId") String etaskId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfCheckinService.listForView(etaskId, currentLoginname()));
    }

    /** 管理员按考核表查时间线（028 人员抽屉；无属主条，横向越权由点码层拦） */
    @PreAuthorize("@farmAction.has('perfCheckin.query')")
    @GetMapping("/list")
    public FarmResponseResult list(@RequestParam("sheetId") String sheetId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfCheckinService.listForAdmin(sheetId));
    }

    /** 登记过程沟通，返回新记录 ID（IdResult 包装，避 String 重载吞 data） */
    @PreAuthorize("@farmAction.has('perfCheckin.add')")
    @PostMapping
    public FarmResponseResult create(@RequestBody CheckinSaveDto dto) {
        String id = perfCheckinService.create(dto, currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /** 修改本人登记的过程沟通（progress 传 null=显式清空） */
    @PreAuthorize("@farmAction.has('perfCheckin.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult update(@PathVariable("id") String id, @RequestBody CheckinSaveDto dto) {
        perfCheckinService.update(id, dto, currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 物理删除本人登记的过程沟通 */
    @PreAuthorize("@farmAction.has('perfCheckin.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delete(@PathVariable("id") String id) {
        perfCheckinService.delete(id, currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    private static String currentLoginname() {
        return FarmUserContextLoader.getCurrentUserKey();
    }
}
