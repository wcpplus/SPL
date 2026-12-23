package org.farm2.skc.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.skc.domain.SkcTagCategory;
import org.farm2.skc.dto.SkcTagCategoryDto;
import org.farm2.skc.service.SkcTagCategoryServiceInter;
import org.farm2.skc.service.SkcTagCategoryRelServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 标签类别
 *
 * @author cbtg自动生成  2025-9-4 19:15:40
 */
@RestController
@RequestMapping("/api/skctagcategory")
public class SkcTagCategoryController {
    @Autowired
    private SkcTagCategoryServiceInter skcTagCategoryServiceImpl;
    @Autowired
    private SkcTagCategoryRelServiceInter skcTagCategoryRelServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTag.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.setPageSize(500);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = skcTagCategoryServiceImpl.searchSkcTagCategory(dataQuery);
        result.runDataHandle(row -> {
            String id = (String) row.get("ID");
            String appmodel = (String) row.get("APPMODEL");
            int num = skcTagCategoryRelServiceImpl.getSkcTagCategoryRelNum(DataQuery.getInstance().addRule(new DBRule("CATEGORYID", id, "=")));
            row.put("TAGNUM", num);
            if (appmodel != null) {
                row.put("APPMODELS", Arrays.stream(appmodel.split(",")).toList());
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**[tree：树形结构使用]
     * 条件查询(树形结构)
     *
     * @param query
     * @return
     @PreAuthorize("@farmAction.has('skcTagCategory.query')")
     @PostMapping("/query") public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
     DataQuery dataQuery = DataQuery.getInstance(query);
     dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
     dataQuery.setRuleAsSql("default", "and (NAME like '%?%')");
     if(!dataQuery.hasRules()){
     dataQuery.addRule(new DBRule("PARENTID","NONE","="));
     }
     DataResult result = skcTagCategoryServiceImpl.searchSkcTagCategory(dataQuery);
     result.runDataHandle(new ResultDataHandle() {
     @Override public void handle(Map<String, Object> row) {
     row.put("isLeaf", skcTagCategoryServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
     }
     });
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     */


    /**[tree：树形结构使用]
     * 查询树
     *
     * @param query
     * @return

     @PreAuthorize("@farmAction.has('skcTagCategory.query')")
     @PostMapping("/tree") public FarmResponseResult treeload(@RequestBody DataQueryDto query) {
     DataQuery dataQuery = DataQuery.getInstance(query);
     dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
     dataQuery.setPageSizeAll();
     dataQuery.setRuleAsSql("default", "and (NAME like '%?%')");
     Object parentid = dataQuery.getRuleValue("PARENTID");
     if (parentid == null || StringUtils.isBlank(parentid.toString())) {
     List<Map<String, Object>> list = new ArrayList<>();
     Map<String, Object> node = new HashMap<>();
     node.put("ID", "NONE");
     node.put("value", "NONE");
     node.put("ICON", Icons.HomeFilled.getSvg());
     node.put("NAME", "标签类别");
     node.put("isLeaf", skcTagCategoryServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
     list.add(node);
     DataResult result = new DataResult(list, 1);
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     DataResult result = skcTagCategoryServiceImpl.searchSkcTagCategory(dataQuery);
     result.runDataHandle(new ResultDataHandle() {
     @Override public void handle(Map<String, Object> row) {
     row.put("isLeaf", skcTagCategoryServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
     row.put("value", row.get("ID"));
     }
     });
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     */


    /**[tree：树形结构使用]
     * 移动节点结构
     *
     * @param paras
     * @return

     @PreAuthorize("@farmAction.has('skcTagCategory.move')")
     @PostMapping("/move") public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
     skcTagCategoryServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
     }
     */

    /**[tree：树形结构使用]
     * 自动设置排序
     *
     * @param ids
     * @return

     @PreAuthorize("@farmAction.has('skcTagCategory.autosort')")
     @PostMapping("/autosort") public FarmResponseResult autosort(@RequestBody List<String> ids) {
     skcTagCategoryServiceImpl.autoSort(ids);
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
     }*/


    /**
     * 添加数据
     *
     * @param skcTagCategoryDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTag.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody SkcTagCategoryDto skcTagCategoryDto) {
        SkcTagCategory catgory = FarmBeanUtils.copyProperties(skcTagCategoryDto, new SkcTagCategory());
        if (skcTagCategoryDto.getAppmodel() != null) {
            catgory.setAppmodel(skcTagCategoryDto.getAppmodel().stream().collect(Collectors.joining(",")));
        }
        SkcTagCategory skcTagCategory = skcTagCategoryServiceImpl.insertSkcTagCategoryEntity(catgory);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, skcTagCategory.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param skcTagCategoryDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTag.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody SkcTagCategoryDto skcTagCategoryDto) {
        skcTagCategoryDto.setId(id);
        SkcTagCategory catgory = FarmBeanUtils.copyProperties(skcTagCategoryDto, new SkcTagCategory());
        if (skcTagCategoryDto.getAppmodel() != null) {
            catgory.setAppmodel(skcTagCategoryDto.getAppmodel().stream().collect(Collectors.joining(",")));
        }
        skcTagCategoryServiceImpl.editSkcTagCategoryEntity(catgory);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTag.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        skcTagCategoryServiceImpl.delSkcTagCategory(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('skcTag.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            skcTagCategoryServiceImpl.delSkcTagCategory(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTag.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        SkcTagCategory skcTagCategory = skcTagCategoryServiceImpl.getSkcTagCategoryById(id);
        SkcTagCategoryDto dto = FarmBeanUtils.copyProperties(skcTagCategory, new SkcTagCategoryDto());
        if (StringUtils.isNotBlank(skcTagCategory.getAppmodel())) {
            dto.setAppmodel(Arrays.stream(skcTagCategory.getAppmodel().split(",")).toList());
        }
        return new FarmResponseResult(FarmResponseCode.SUCESS, dto);
    }
}
