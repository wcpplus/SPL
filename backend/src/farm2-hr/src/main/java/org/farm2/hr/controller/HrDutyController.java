package org.farm2.hr.controller;

import jakarta.validation.Valid;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.domain.HrDuty;
import org.farm2.hr.dto.HrDutyDto;
import org.farm2.hr.service.HrDutyServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 职务
 *
 * @author farm2-hr
 */
@RestController
@RequestMapping("/api/hrduty")
public class HrDutyController {
    @Autowired
    private HrDutyServiceInter hrDutyServiceImpl;

    /**
     * 条件查询
     */
    @PreAuthorize("@farmAction.has('hrDuty.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        //默认按职等高低排序（未挂职等的职务由 DAO 哨兵值 999999 排最后）
        dataQuery.addDefaultSort(new DBSort("GRADELEVEL", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ? or CODE like ?)", FarmDbLikeModel.ALL);
        DataResult result = hrDutyServiceImpl.searchDuty(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 启用职务轻量下拉（全量 [{id,name,code}]，小表内存过滤；选择器用）。
     * 必须 setPageSizeAll（setCount(false) 不关分页，默认 10 条静默截断）。
     */
    @PreAuthorize("@farmAction.has('hrDuty.query')")
    @GetMapping("/map")
    public FarmResponseResult map() {
        DataQuery dataQuery = DataQuery.getInstance()
                .addRule(new DBRule("STATE", "1", "="))
                .addSort(new DBSort("NAME", DBSort.SORT_TYPE.ASC))
                .setCount(false).setPageSizeAll();
        List<Map<String, String>> list = hrDutyServiceImpl.getDutyList(dataQuery).stream()
                .map(d -> {
                    Map<String, String> m = new LinkedHashMap<>();
                    m.put("id", d.getId());
                    m.put("name", d.getName());
                    m.put("code", d.getCode());
                    return m;
                }).toList();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, list);
    }

    /**
     * 添加数据
     */
    @PreAuthorize("@farmAction.has('hrDuty.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody HrDutyDto dto) {
        HrDuty entity = hrDutyServiceImpl.insertDutyEntity(FarmBeanUtils.copyProperties(dto, new HrDuty()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 修改数据
     */
    @PreAuthorize("@farmAction.has('hrDuty.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody HrDutyDto dto) {
        dto.setId(id);
        hrDutyServiceImpl.editDutyEntity(FarmBeanUtils.copyProperties(dto, new HrDuty()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据（逻辑删除，带引用保护）
     */
    @PreAuthorize("@farmAction.has('hrDuty.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        hrDutyServiceImpl.delDuty(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据（逻辑删除，带引用保护）
     */
    @PreAuthorize("@farmAction.has('hrDuty.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            hrDutyServiceImpl.delDuty(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     */
    @PreAuthorize("@farmAction.has('hrDuty.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        HrDuty entity = hrDutyServiceImpl.getDutyById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("职务不存在:?", id));
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(entity, new HrDutyDto()));
    }
}
