package org.farm2.demo.controller;

import jakarta.validation.Valid;
import org.farm2.demo.domain.DemoTask;
import org.farm2.demo.dto.DemoTaskDto;
import org.farm2.demo.service.DemoTaskServiceInter;
import org.farm2.base.exception.FarmExceptionUtils;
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
 * 演示任务（单表维护规范验证样例）
 *
 * @author farm2-demo
 */
@RestController
@RequestMapping("/api/demotask")
public class DemoTaskController {
    @Autowired
    private DemoTaskServiceInter demoTaskServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('demoTask.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (TITLE like ?)", FarmDbLikeModel.ALL);
        DataResult result = demoTaskServiceImpl.searchDemoTask(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 添加数据
     *
     * @param demoTaskDto
     * @return
     */
    @PreAuthorize("@farmAction.has('demoTask.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody DemoTaskDto demoTaskDto) {
        DemoTask demoTask = demoTaskServiceImpl.insertDemoTaskEntity(FarmBeanUtils.copyProperties(demoTaskDto, new DemoTask()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, demoTask.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param demoTaskDto
     * @return
     */
    @PreAuthorize("@farmAction.has('demoTask.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody DemoTaskDto demoTaskDto) {
        demoTaskDto.setId(id);
        demoTaskServiceImpl.editDemoTaskEntity(FarmBeanUtils.copyProperties(demoTaskDto, new DemoTask()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('demoTask.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        demoTaskServiceImpl.delDemoTask(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('demoTask.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            demoTaskServiceImpl.delDemoTask(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('demoTask.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        DemoTask demoTask = demoTaskServiceImpl.getDemoTaskById(id);
        FarmExceptionUtils.throwNullEx(demoTask, I18n.msg("演示任务不存在:?", id));
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(demoTask, new DemoTaskDto()));
    }
}
