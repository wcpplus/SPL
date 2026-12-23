package org.farm2.form.controller;

import org.farm2.form.dto.FormTreeDto;
import org.farm2.form.service.FormVersionServiceInter;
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
 * 表单版本（设计器数据接口：草稿/发布）
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/formversion")
public class FormVersionController {

    @Autowired
    private FormVersionServiceInter formVersionServiceImpl;

    /** 取草稿树（无草稿从当前发布复制；readonly=1 只读预览——无草稿直接返回发布树，不在定义下建草稿行） */
    @PreAuthorize("@farmAction.has('formDesign.query')")
    @GetMapping("/draft")
    public FarmResponseResult getDraft(@RequestParam String defineid,
                                       @RequestParam(required = false) String readonly) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                "1".equals(readonly)
                        ? formVersionServiceImpl.getDraftReadonly(defineid)
                        : formVersionServiceImpl.getDraft(defineid));
    }

    /** 草稿整树保存 */
    @PreAuthorize("@farmAction.has('formDesign.save')")
    @PutMapping("/draft")
    public FarmResponseResult saveDraft(@RequestParam String defineid, @RequestBody FormTreeDto tree) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                formVersionServiceImpl.saveDraft(defineid, tree));
    }

    /** 保存并发布为新版本 */
    @PreAuthorize("@farmAction.has('formDesign.publish')")
    @PostMapping("/publish")
    public FarmResponseResult publish(@RequestParam String defineid, @RequestBody FormTreeDto tree) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                formVersionServiceImpl.publish(defineid, tree));
    }

    /** 取当前发布树 */
    @PreAuthorize("@farmAction.has('formDesign.query')")
    @GetMapping("/published")
    public FarmResponseResult getPublished(@RequestParam String defineid) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                formVersionServiceImpl.getPublished(defineid));
    }
}
