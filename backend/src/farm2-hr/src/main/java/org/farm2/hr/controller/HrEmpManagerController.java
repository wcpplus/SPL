package org.farm2.hr.controller;

import jakarta.validation.Valid;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.domain.HrEmpManager;
import org.farm2.hr.dto.ManagerChangeDto;
import org.farm2.hr.dto.ManagerCorrectDto;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 员工汇报关系（不提供标准 add/edit——只追加留痕，变动走 change/correct；
 * del 为逻辑删 STATE='9'，当前有效记录禁止删除）
 *
 * @author farm2-hr
 */
@RestController
@RequestMapping("/api/hrempmanager")
public class HrEmpManagerController {
    @Autowired
    private HrEmpManagerServiceInter hrEmpManagerServiceImpl;

    /**
     * 条件查询（汇报关系历史：USERKEY 规则 + STARTDATE DESC）
     */
    @PreAuthorize("@farmAction.has('hrEmpManager.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("STARTDATE", DBSort.SORT_TYPE.DESC));
        DataResult result = hrEmpManagerServiceImpl.searchEmpManager(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 数据浏览
     */
    @PreAuthorize("@farmAction.has('hrEmpManager.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        HrEmpManager entity = hrEmpManagerServiceImpl.getEmpManagerById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("汇报关系记录不存在:?", id));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity);
    }

    /**
     * 删除汇报关系（逻辑删 STATE='9'；当前有效记录禁止删除，应先换上级或结束任职）
     */
    @PreAuthorize("@farmAction.has('hrEmpManager.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        hrEmpManagerServiceImpl.delEmpManager(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 变更直属上级（旧记录填 ENDDATE + 插入新记录）
     */
    @PreAuthorize("@farmAction.has('hrEmpManager.change')")
    @PostMapping("/change")
    public FarmResponseResult change(@Valid @RequestBody ManagerChangeDto dto) {
        HrEmpManager entity = hrEmpManagerServiceImpl.changeManager(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 历史纠错（旧记录 STATE='0' 作废 + 重开一条正确记录）
     */
    @PreAuthorize("@farmAction.has('hrEmpManager.correct')")
    @PostMapping("/correct")
    public FarmResponseResult correct(@Valid @RequestBody ManagerCorrectDto dto) {
        HrEmpManager entity = hrEmpManagerServiceImpl.correct(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 刷新汇报关系（管理端手动重推自动线：岗位/职等等元数据编辑后收口口径变化；
     * 手工线跳过、落空补建、变化结束旧线开新线）。
     */
    @PreAuthorize("@farmAction.has('hrEmpManager.change')")
    @PostMapping("/rederive")
    public FarmResponseResult rederive(@RequestParam(required = false) String orgid) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                hrEmpManagerServiceImpl.rederiveScope(orgid));
    }
}
