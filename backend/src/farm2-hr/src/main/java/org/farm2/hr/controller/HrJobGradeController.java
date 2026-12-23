package org.farm2.hr.controller;

import jakarta.validation.Valid;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.domain.HrJobGrade;
import org.farm2.hr.dto.HrJobGradeDto;
import org.farm2.hr.service.HrJobGradeServiceInter;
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
 * 职等
 *
 * @author farm2-hr
 */
@RestController
@RequestMapping("/api/hrgrade")
public class HrJobGradeController {
    @Autowired
    private HrJobGradeServiceInter hrJobGradeServiceImpl;

    /**
     * 条件查询
     */
    @PreAuthorize("@farmAction.has('hrGrade.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("LEVELNUM", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ? or CODE like ?)", FarmDbLikeModel.ALL);
        DataResult result = hrJobGradeServiceImpl.searchGrade(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 添加数据
     */
    @PreAuthorize("@farmAction.has('hrGrade.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody HrJobGradeDto dto) {
        HrJobGrade entity = hrJobGradeServiceImpl.insertGradeEntity(FarmBeanUtils.copyProperties(dto, new HrJobGrade()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 修改数据
     */
    @PreAuthorize("@farmAction.has('hrGrade.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody HrJobGradeDto dto) {
        dto.setId(id);
        hrJobGradeServiceImpl.editGradeEntity(FarmBeanUtils.copyProperties(dto, new HrJobGrade()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据（逻辑删除，带引用保护）
     */
    @PreAuthorize("@farmAction.has('hrGrade.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        hrJobGradeServiceImpl.delGrade(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据（逻辑删除，带引用保护）
     */
    @PreAuthorize("@farmAction.has('hrGrade.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            hrJobGradeServiceImpl.delGrade(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     */
    @PreAuthorize("@farmAction.has('hrGrade.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        HrJobGrade entity = hrJobGradeServiceImpl.getGradeById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("职等不存在:?", id));
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(entity, new HrJobGradeDto()));
    }
}
