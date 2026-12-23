package org.farm2.hr.controller;

import jakarta.validation.Valid;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.domain.HrJobSeries;
import org.farm2.hr.dto.HrJobSeriesDto;
import org.farm2.hr.service.HrJobSeriesServiceInter;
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
 * 岗位序列
 *
 * @author farm2-hr
 */
@RestController
@RequestMapping("/api/hrseries")
public class HrJobSeriesController {
    @Autowired
    private HrJobSeriesServiceInter hrJobSeriesServiceImpl;

    /**
     * 条件查询
     */
    @PreAuthorize("@farmAction.has('hrSeries.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ? or CODE like ?)", FarmDbLikeModel.ALL);
        DataResult result = hrJobSeriesServiceImpl.searchSeries(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 添加数据
     */
    @PreAuthorize("@farmAction.has('hrSeries.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody HrJobSeriesDto dto) {
        HrJobSeries entity = hrJobSeriesServiceImpl.insertSeriesEntity(FarmBeanUtils.copyProperties(dto, new HrJobSeries()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 修改数据
     */
    @PreAuthorize("@farmAction.has('hrSeries.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody HrJobSeriesDto dto) {
        dto.setId(id);
        hrJobSeriesServiceImpl.editSeriesEntity(FarmBeanUtils.copyProperties(dto, new HrJobSeries()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据（逻辑删除，带引用保护）
     */
    @PreAuthorize("@farmAction.has('hrSeries.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        hrJobSeriesServiceImpl.delSeries(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据（逻辑删除，带引用保护）
     */
    @PreAuthorize("@farmAction.has('hrSeries.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            hrJobSeriesServiceImpl.delSeries(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     */
    @PreAuthorize("@farmAction.has('hrSeries.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        HrJobSeries entity = hrJobSeriesServiceImpl.getSeriesById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("岗位序列不存在:?", id));
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(entity, new HrJobSeriesDto()));
    }
}
