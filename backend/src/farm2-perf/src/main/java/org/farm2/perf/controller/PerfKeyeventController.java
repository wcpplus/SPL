package org.farm2.perf.controller;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.dto.process.KeyeventSaveDto;
import org.farm2.perf.service.PerfKeyeventServiceInter;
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
 * 关键事件（keyevent）HTTP 面（F4，D-87 仅管理端登记）。
 * 5 端点：view 评分窗评价人只读通道（匿名硬拒）、list 管理员查询、POST 登记、
 * PUT 修改（KEYEVENT_EDIT 双快照审计）、DELETE 物理删+审计。硬校全在服务层与 PerfProcessGuard。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfkeyevent")
public class PerfKeyeventController {

    private final PerfKeyeventServiceInter perfKeyeventService;

    public PerfKeyeventController(PerfKeyeventServiceInter perfKeyeventService) {
        this.perfKeyeventService = perfKeyeventService;
    }

    /** 评分窗只读通道：实名评价任务的评价人可查，匿名任务服务层硬拒 */
    @PreAuthorize("@farmAction.has('perfKeyevent.view')")
    @GetMapping("/view")
    public FarmResponseResult view(@RequestParam("etaskId") String etaskId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfKeyeventService.listForView(etaskId, currentLoginname()));
    }

    /** 管理员按考核表查事件时间线（028 人员抽屉；无属主条，横向越权由点码层拦） */
    @PreAuthorize("@farmAction.has('perfKeyevent.query')")
    @GetMapping("/list")
    public FarmResponseResult list(@RequestParam("sheetId") String sheetId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfKeyeventService.listForAdmin(sheetId));
    }

    /** 登记关键事件（只追加），返回新记录 ID（IdResult 包装，避 String 重载吞 data） */
    @PreAuthorize("@farmAction.has('perfKeyevent.add')")
    @PostMapping
    public FarmResponseResult create(@RequestBody KeyeventSaveDto dto) {
        String id = perfKeyeventService.create(dto, currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /** 修改关键事件（KEYEVENT_EDIT 双快照审计，持 edit 点码者；校验/门禁同登记） */
    @PreAuthorize("@farmAction.has('perfKeyevent.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult update(@PathVariable("id") String id, @RequestBody KeyeventSaveDto dto) {
        perfKeyeventService.update(id, dto, currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 物理删除关键事件（KEYEVENT_DELETE 审计留痕，持 del 点码者均可） */
    @PreAuthorize("@farmAction.has('perfKeyevent.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delete(@PathVariable("id") String id) {
        perfKeyeventService.delete(id, currentLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    private static String currentLoginname() {
        return FarmUserContextLoader.getCurrentUserKey();
    }
}
