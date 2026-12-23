package org.farm2.flow.controller;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.dto.DoSortDto;
import org.farm2.flow.domain.FlowCategory;
import org.farm2.flow.service.FlowCategoryServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.web.dto.IdDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 流程分类（树形）
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/flowcategory")
public class FlowCategoryController {

    @Autowired
    private FlowCategoryServiceInter flowCategoryServiceImpl;

    /** 分类树（Data_tree 懒加载数据源） */
    @PreAuthorize("@farmAction.has('flowCategory.query')")
    @PostMapping("/tree")
    public FarmResponseResult tree(@RequestBody DataQueryDto query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowCategoryServiceImpl.getTreeData(DataQuery.getInstance(query)));
    }

    /** 分类路径（祖先链含自身；树选择器编辑回显展开用，蓝本 localorg/loadOrgPath） */
    @PreAuthorize("@farmAction.has('flowCategory.query')")
    @PostMapping("/path")
    public FarmResponseResult path(@RequestBody IdDto idDto) {
        if (StringUtils.isBlank(idDto.getId())) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, List.of());
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowCategoryServiceImpl.getPath(idDto.getId()));
    }

    /** 新增分类 */
    @PreAuthorize("@farmAction.has('flowCategory.add')")
    @PostMapping
    public FarmResponseResult add(@RequestBody FlowCategory entity) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowCategoryServiceImpl.insert(entity).getId());
    }

    /** 修改分类 */
    @PreAuthorize("@farmAction.has('flowCategory.edit')")
    @PutMapping
    public FarmResponseResult edit(@RequestBody FlowCategory entity) {
        flowCategoryServiceImpl.update(entity);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 移动分类（ids=被移动分类，id=目标父分类，NONE=顶级；禁止移入自身子孙） */
    @PreAuthorize("@farmAction.has('flowCategory.move')")
    @PostMapping("/move")
    public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
        flowCategoryServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 分类排序（id=被排序分类，parentId=所在父分类，sort=目标位置，从1开始） */
    @PreAuthorize("@farmAction.has('flowCategory.move')")
    @PostMapping("/doSort")
    public FarmResponseResult doSort(@RequestBody DoSortDto sortDto) {
        flowCategoryServiceImpl.doSort(sortDto.getId(), sortDto.getParentId(), sortDto.getSort());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 删除分类（有子节点/被定义引用则拒） */
    @PreAuthorize("@farmAction.has('flowCategory.del')")
    @PostMapping("/del")
    public FarmResponseResult del(@RequestBody FlowCategory entity) {
        flowCategoryServiceImpl.delete(entity.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }
}
