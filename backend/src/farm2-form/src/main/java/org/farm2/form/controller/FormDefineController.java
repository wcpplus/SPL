package org.farm2.form.controller;

import org.farm2.form.domain.FormDefine;
import org.farm2.form.dto.FormDefineDelDto;
import org.farm2.form.dto.FormDefineSetCategoryDto;
import org.farm2.form.face.FormRefInfo;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 表单定义
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/formdefine")
public class FormDefineController {

    @Autowired
    private FormDefineServiceInter formDefineServiceImpl;

    /** 分页查询（可按 CATEGORYID 过滤；default 规则=按表单名称模糊；防御性过滤 STATE=9 历史逻辑删残留） */
    @PreAuthorize("@farmAction.has('formDefine.query')")
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addRule(new DBRule("STATE", "9", "<>"));
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                formDefineServiceImpl.search(dataQuery));
    }

    /** 详情 */
    @PreAuthorize("@farmAction.has('formDefine.query')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                formDefineServiceImpl.getById(id));
    }

    /** 新增定义（校验 KEY 格式+唯一） */
    @PreAuthorize("@farmAction.has('formDefine.add')")
    @PostMapping
    public FarmResponseResult add(@RequestBody FormDefine entity) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                formDefineServiceImpl.insert(entity).getId());
    }

    /** 修改定义（KEY 不可改） */
    @PreAuthorize("@farmAction.has('formDefine.edit')")
    @PutMapping
    public FarmResponseResult edit(@RequestBody FormDefine entity) {
        formDefineServiceImpl.update(entity);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 锚点 KEY 注册清单（后端枚举）+ 占用状态（新建表单选择锚点用） */
    @PreAuthorize("@farmAction.has('formDefine.query')")
    @GetMapping("/anchorkeys")
    public FarmResponseResult anchorKeys() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                formDefineServiceImpl.getAnchorKeys());
    }

    /** 批量查表单业务引用（聚合各模块 face 上报；表单管理列表「引用」列用） */
    @PreAuthorize("@farmAction.has('formDefine.query')")
    @GetMapping("/refs")
    public FarmResponseResult refs(@RequestParam String formkeys) {
        Map<String, List<FormRefInfo>> result = new HashMap<>();
        for (String formkey : formkeys.split(",")) {
            if (!formkey.isBlank()) {
                result.put(formkey, formDefineServiceImpl.getRefs(formkey));
            }
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /** 批量设置分类（categoryid=NONE 移到未分类） */
    @PreAuthorize("@farmAction.has('formDefine.edit')")
    @PostMapping("/setcategory")
    public FarmResponseResult setCategory(@RequestBody FormDefineSetCategoryDto dto) {
        formDefineServiceImpl.batchSetCategory(dto.getIds(), dto.getCategoryid());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 删除定义（批量；锚点/被引用则拒，放行后物理级联删） */
    @PreAuthorize("@farmAction.has('formDefine.del')")
    @PostMapping("/del")
    public FarmResponseResult del(@RequestBody FormDefineDelDto dto) {
        for (String id : dto.getIds()) {
            formDefineServiceImpl.delete(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }
}
