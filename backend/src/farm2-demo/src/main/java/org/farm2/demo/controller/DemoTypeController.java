package org.farm2.demo.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.dto.DoSortDto;
import org.farm2.base.elementplus.Icons;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.demo.domain.DemoType;
import org.farm2.demo.dto.DemoTypeDto;
import org.farm2.demo.service.DemoTypeServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 演示分类（单表维护规范树形样例）
 *
 * @author farm2-demo
 */
@RestController
@RequestMapping("/api/demotype")
public class DemoTypeController {
    @Autowired
    private DemoTypeServiceInter demoTypeServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('demoType.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = demoTypeServiceImpl.searchDemoType(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * [tree：树形结构使用]
     * 查询树（懒加载：无parentid返回虚拟根数组；有parentid返回直接子节点）
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('demoType.query')")
    @PostMapping("/tree")
    public FarmResponseResult treeload(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setPageSizeAll();
        dataQuery.setPageSize(100);
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        Object parentid = dataQuery.getRuleValue("PARENTID");
        if (parentid == null || StringUtils.isBlank(parentid.toString())) {
            //虚拟根节点
            List<Map<String, Object>> list = new ArrayList<>();
            Map<String, Object> node = new HashMap<>();
            node.put("ID", "NONE");
            node.put("value", "NONE");
            node.put("icon", Icons.HomeFilled.getSvg());
            node.put("NAME", "演示分类");
            node.put("isLeaf", demoTypeServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
            list.add(node);
            DataResult result = new DataResult(list, 1);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
        DataResult result = demoTypeServiceImpl.searchDemoType(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", demoTypeServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
                row.put("value", row.get("ID"));
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * [tree：树形结构使用]
     * 移动节点结构
     *
     * @param paras
     * @return
     */
    @PreAuthorize("@farmAction.has('demoType.move')")
    @PostMapping("/move")
    public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
        demoTypeServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /**
     * [tree：树形结构使用]
     * 设置分类排序（插入指定位置）
     *
     * @param sortDto
     * @return
     */
    @PreAuthorize("@farmAction.has('demoType.move')")
    @PostMapping("/doSort")
    public FarmResponseResult doSort(@RequestBody DoSortDto sortDto) {
        demoTypeServiceImpl.doSort(sortDto.getId(), sortDto.getParentId(), sortDto.getSort());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /**
     * [tree：树形结构使用]
     * 自动设置排序（按ids顺序重排SORTCODE）
     *
     * @param ids
     * @return
     */
    @PreAuthorize("@farmAction.has('demoType.autosort')")
    @PostMapping("/autosort")
    public FarmResponseResult autosort(@RequestBody List<String> ids) {
        demoTypeServiceImpl.autoSort(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /**
     * 添加数据
     *
     * @param demoTypeDto
     * @return
     */
    @PreAuthorize("@farmAction.has('demoType.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody DemoTypeDto demoTypeDto) {
        DemoType demoType = demoTypeServiceImpl.insertDemoTypeEntity(FarmBeanUtils.copyProperties(demoTypeDto, new DemoType()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, demoType.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param demoTypeDto
     * @return
     */
    @PreAuthorize("@farmAction.has('demoType.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody DemoTypeDto demoTypeDto) {
        demoTypeDto.setId(id);
        demoTypeServiceImpl.editDemoTypeEntity(FarmBeanUtils.copyProperties(demoTypeDto, new DemoType()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('demoType.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        demoTypeServiceImpl.delDemoType(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('demoType.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            demoTypeServiceImpl.delDemoType(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('demoType.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        DemoType demoType = demoTypeServiceImpl.getDemoTypeById(id);
        FarmExceptionUtils.throwNullEx(demoType, I18n.msg("演示分类不存在:?", id));
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(demoType, new DemoTypeDto()));
    }
}
