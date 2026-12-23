package org.farm2.flow.controller;

import org.farm2.flow.dto.FlowDraftDto;
import org.farm2.flow.service.FlowVersionServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 流程设计（设计器数据接口：草稿/发布/历史版本；flowNode 节点清单类接口 M4.1b 加入）
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/flowdesign")
public class FlowDesignController {

    @Autowired
    private FlowVersionServiceInter flowVersionServiceImpl;

    /** 取草稿（无草稿从当前发布复制；无发布则空图） */
    @PreAuthorize("@farmAction.has('flowDesign.query')")
    @GetMapping("/draft")
    public FarmResponseResult getDraft(@RequestParam String defineid) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowVersionServiceImpl.getDraft(defineid));
    }

    /** 草稿保存（FLOWJSON + 节点参数整批重建） */
    @PreAuthorize("@farmAction.has('flowDesign.save')")
    @PutMapping("/draft")
    public FarmResponseResult saveDraft(@RequestParam String defineid, @RequestBody FlowDraftDto draft) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowVersionServiceImpl.saveDraft(defineid, draft));
    }

    /** 结构校验 + 级联发布内联表单 + 保存并发布为新版本 */
    @PreAuthorize("@farmAction.has('flowDesign.publish')")
    @PostMapping("/publish")
    public FarmResponseResult publish(@RequestParam String defineid, @RequestBody FlowDraftDto draft) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowVersionServiceImpl.publish(defineid, draft));
    }

    /** 定义下全部版本行（历史版本列表） */
    @PreAuthorize("@farmAction.has('flowDesign.query')")
    @GetMapping("/versions")
    public FarmResponseResult getVersions(@RequestParam String defineid) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowVersionServiceImpl.getVersions(defineid));
    }

    /** 取指定版本图（含节点参数；查看发布/历史版本用） */
    @PreAuthorize("@farmAction.has('flowDesign.query')")
    @GetMapping("/version")
    public FarmResponseResult getVersion(@RequestParam String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowVersionServiceImpl.getVersionDto(id));
    }

    /** 将草稿重置为当前已发布版本（含引用表单草稿一并重置；已发布版本不变） */
    @PreAuthorize("@farmAction.has('flowDesign.save')")
    @PostMapping("/reset")
    public FarmResponseResult reset(@RequestParam String defineid) {
        flowVersionServiceImpl.resetToPublished(defineid);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }
}
