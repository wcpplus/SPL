package org.farm2.form.controller;

import org.farm2.form.domain.FormCategory;
import org.farm2.form.service.FormCategoryServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 表单分类（树形）
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/formcategory")
public class FormCategoryController {

    @Autowired
    private FormCategoryServiceInter formCategoryServiceImpl;

    /** 分类树（Data_tree 懒加载数据源） */
    @PreAuthorize("@farmAction.has('formCategory.query')")
    @PostMapping("/tree")
    public FarmResponseResult tree(@RequestBody DataQueryDto query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                formCategoryServiceImpl.getTreeData(DataQuery.getInstance(query)));
    }

    /** 新增分类 */
    @PreAuthorize("@farmAction.has('formCategory.add')")
    @PostMapping
    public FarmResponseResult add(@RequestBody FormCategory entity) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                formCategoryServiceImpl.insert(entity).getId());
    }

    /** 修改分类 */
    @PreAuthorize("@farmAction.has('formCategory.edit')")
    @PutMapping
    public FarmResponseResult edit(@RequestBody FormCategory entity) {
        formCategoryServiceImpl.update(entity);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 删除分类（有子节点/被定义引用则拒） */
    @PreAuthorize("@farmAction.has('formCategory.del')")
    @PostMapping("/del")
    public FarmResponseResult del(@RequestBody FormCategory entity) {
        formCategoryServiceImpl.delete(entity.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }
}
