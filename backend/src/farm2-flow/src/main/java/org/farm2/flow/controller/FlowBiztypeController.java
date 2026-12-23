package org.farm2.flow.controller;

import jakarta.validation.Valid;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.flow.domain.FlowBiztype;
import org.farm2.flow.dto.FlowBiztypeDto;
import org.farm2.flow.service.FlowBiztypeServiceInter;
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

/**
 * 流程业务分组（流程定义"业务类型"的动态维护；入口=流程管理工具栏【业务分组定义】）
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/flowbiztype")
public class FlowBiztypeController {
    @Autowired
    private FlowBiztypeServiceInter flowBiztypeServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('flowBiztype.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ? or TYPEKEY like ?)", FarmDbLikeModel.ALL);
        DataResult result = flowBiztypeServiceImpl.search(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 添加数据
     *
     * @param dto
     * @return
     */
    @PreAuthorize("@farmAction.has('flowBiztype.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody FlowBiztypeDto dto) {
        FlowBiztype entity = flowBiztypeServiceImpl.insert(FarmBeanUtils.copyProperties(dto, new FlowBiztype()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param dto
     * @return
     */
    @PreAuthorize("@farmAction.has('flowBiztype.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody FlowBiztypeDto dto) {
        dto.setId(id);
        flowBiztypeServiceImpl.update(FarmBeanUtils.copyProperties(dto, new FlowBiztype()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据（系统保留行禁删；有流程引用禁删）
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('flowBiztype.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        flowBiztypeServiceImpl.delete(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('flowBiztype.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        FlowBiztype entity = flowBiztypeServiceImpl.getById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("业务分组不存在:?", id));
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(entity, new FlowBiztypeDto()));
    }
}
