package org.farm2.luser.controller;

import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.luser.dto.LocalContactDto;
import org.farm2.luser.domain.LocalContacts;
import org.farm2.luser.service.LocalContactsServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.i18n.I18n;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 用户联系方式（IAM 域，v0.17.0 从 farm2-external 归位）。
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/localcontacts")
public class LocalContactsController {

    private final LocalContactsServiceInter localContactsService;

    public LocalContactsController(LocalContactsServiceInter localContactsService) {
        this.localContactsService = localContactsService;
    }

    /** 台账查询（JOIN 用户姓名，仅有效行；默认检索：登录名/姓名/联系方式值） */
    @PreAuthorize("@farmAction.has('localContacts.query')")
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody DataQueryDto queryDto) {
        DataResult result = localContactsService.searchContacts(DataQuery.getInstance(queryDto));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /** 单条详情（行编辑/查看回显） */
    @PreAuthorize("@farmAction.has('localContacts.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        LocalContacts entity = localContactsService.getById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("联系方式不存在:?", id));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                FarmBeanUtils.copyProperties(entity, new LocalContactDto()));
    }

    /** 新增（组内首条自动首选） */
    @PreAuthorize("@farmAction.has('localContacts.add')")
    @PostMapping
    public FarmResponseResult add(@RequestBody LocalContactDto dto) {
        LocalContacts saved = localContactsService.createContact(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, saved.getId());
    }

    /** 修改（归属用户/来源不可改） */
    @PreAuthorize("@farmAction.has('localContacts.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult edit(@PathVariable String id, @RequestBody LocalContactDto dto) {
        dto.setId(id);
        localContactsService.updateContact(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 单条软删（删首选自动补首选） */
    @PreAuthorize("@farmAction.has('localContacts.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult del(@PathVariable String id) {
        localContactsService.deleteContact(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /** 批量软删 */
    @PreAuthorize("@farmAction.has('localContacts.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDel(@RequestBody List<String> ids) {
        localContactsService.batchDelete(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }
}
