package org.farm2.perf.controller;

import jakarta.validation.Valid;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.domain.PerfTtag;
import org.farm2.perf.dto.PerfTtagDto;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfTtagServiceInter;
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
 * 目标标签（目标管理页【标签管理】弹窗的数据源；目标表单/筛选器的启用标签选项复用 /query）
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfttag")
public class PerfTtagController {
    @Autowired
    private PerfTtagServiceInter perfTtagServiceImpl;

    /**
     * 条件查询（默认排序 SORTCODE ASC；启用标签选项=规则 STATE=1 查询，共用本端点）
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTtag.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ? or TAGKEY like ?)", FarmDbLikeModel.ALL);
        DataResult result = perfTtagServiceImpl.searchPerfTtag(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 添加数据
     *
     * @param dto
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTtag.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody PerfTtagDto dto) {
        PerfTtag entity = perfTtagServiceImpl.insertPerfTtagEntity(FarmBeanUtils.copyProperties(dto, new PerfTtag()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 修改数据（TAGKEY 创建后不可改）
     *
     * @param id
     * @param dto
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTtag.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody PerfTtagDto dto) {
        dto.setId(id);
        perfTtagServiceImpl.editPerfTtagEntity(FarmBeanUtils.copyProperties(dto, new PerfTtag()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据（被目标引用时拒绝）
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTtag.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        perfTtagServiceImpl.delPerfTtag(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('perfTtag.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            perfTtagServiceImpl.delPerfTtag(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTtag.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        PerfTtag entity = perfTtagServiceImpl.getPerfTtagById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("目标标签不存在:?", id));
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(entity, new PerfTtagDto()));
    }

    /**
     * 按传入 ids 顺序重排位次
     *
     * @param ids 标签ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('perfTtag.edit')")
    @PostMapping("/sort")
    public FarmResponseResult sortSubmit(@RequestBody List<String> ids) {
        perfTtagServiceImpl.sortPerfTtags(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }
}
