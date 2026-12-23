package org.farm2.hr.controller;

import jakarta.validation.Valid;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.domain.HrJobLevel;
import org.farm2.hr.dto.HrJobLevelDto;
import org.farm2.hr.service.HrJobLevelServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 职级
 *
 * @author farm2-hr
 */
@RestController
@RequestMapping("/api/hrlevel")
public class HrJobLevelController {
    @Autowired
    private HrJobLevelServiceInter hrJobLevelServiceImpl;

    /**
     * 条件查询
     */
    @PreAuthorize("@farmAction.has('hrLevel.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ? or CODE like ?)", FarmDbLikeModel.ALL);
        DataResult result = hrJobLevelServiceImpl.searchLevel(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 添加数据
     */
    @PreAuthorize("@farmAction.has('hrLevel.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody HrJobLevelDto dto) {
        HrJobLevel entity = hrJobLevelServiceImpl.insertLevelEntity(FarmBeanUtils.copyProperties(dto, new HrJobLevel()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 修改数据
     */
    @PreAuthorize("@farmAction.has('hrLevel.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody HrJobLevelDto dto) {
        dto.setId(id);
        hrJobLevelServiceImpl.editLevelEntity(FarmBeanUtils.copyProperties(dto, new HrJobLevel()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据（逻辑删除，带引用保护）
     */
    @PreAuthorize("@farmAction.has('hrLevel.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        hrJobLevelServiceImpl.delLevel(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据（逻辑删除，带引用保护）
     */
    @PreAuthorize("@farmAction.has('hrLevel.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            hrJobLevelServiceImpl.delLevel(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     */
    @PreAuthorize("@farmAction.has('hrLevel.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        HrJobLevel entity = hrJobLevelServiceImpl.getLevelById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("职级不存在:?", id));
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(entity, new HrJobLevelDto()));
    }
}
