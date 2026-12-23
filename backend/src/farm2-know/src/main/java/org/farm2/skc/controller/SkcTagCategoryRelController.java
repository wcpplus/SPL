package org.farm2.skc.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.elementplus.Icons;
import org.farm2.skc.domain.SkcTagCategory;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.domain.SkcTagCategoryRel;
import org.farm2.skc.dto.BindTagCategoryDto;
import org.farm2.skc.dto.SkcTagCategoryRelDto;
import org.farm2.skc.service.SkcTagCategoryServiceInter;
import org.farm2.skc.service.SkcTagCategoryRelServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.db.ResultDataHandle;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 标签类别多对多
 *
 * @author cbtg自动生成  2025-9-4 19:18:19
 */
@RestController
@RequestMapping("/api/skctagcategoryrel")
public class SkcTagCategoryRelController {
    @Autowired
    private SkcTagCategoryRelServiceInter skcTagCategoryRelServiceImpl;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcTagCategoryServiceInter skcTagCategoryServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTagCategoryRel.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);

        if (StringUtils.isNotBlank((String) dataQuery.getRuleValue("TAGIDS"))) {
            String TAGIDS = ((String) dataQuery.getRuleValue("TAGIDS")).replace("-", ",");

            dataQuery.addRule(new WhereInRule("TAGID", FarmStringUtils.splitString(TAGIDS).stream().collect(Collectors.toSet())));

            dataQuery.removeRule("TAGIDS");
        }


        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = skcTagCategoryRelServiceImpl.searchSkcTagCategoryRel(dataQuery);
        result.runDataHandle((node) -> {
            String tagId = (String) node.get("TAGID");
            String categoryId = (String) node.get("CATEGORYID");
            SkcTag tag = skcTagServiceImpl.getSkcTagById(tagId);
            SkcTagCategory category = skcTagCategoryServiceImpl.getSkcTagCategoryById(categoryId);
            node.put("TAG", tag != null ? tag.getName() : "已失效");
            node.put("CATEGORY", category != null ? category.getName() : "已失效");
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**[tree：树形结构使用]
     * 条件查询(树形结构)
     *
     * @param query
     * @return
     @PreAuthorize("@farmAction.has('skcTagCategoryRel.query')")
     @PostMapping("/query") public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
     DataQuery dataQuery = DataQuery.getInstance(query);
     dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
     dataQuery.setRuleAsSql("default", "and (NAME like '%?%')");
     if(!dataQuery.hasRules()){
     dataQuery.addRule(new DBRule("PARENTID","NONE","="));
     }
     DataResult result = skcTagCategoryRelServiceImpl.searchSkcTagCategoryRel(dataQuery);
     result.runDataHandle(new ResultDataHandle() {
     @Override public void handle(Map<String, Object> row) {
     row.put("isLeaf", skcTagCategoryRelServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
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

     @PreAuthorize("@farmAction.has('skcTagCategoryRel.query')")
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
     node.put("NAME", "标签类别多对多");
     node.put("isLeaf", skcTagCategoryRelServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
     list.add(node);
     DataResult result = new DataResult(list, 1);
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     DataResult result = skcTagCategoryRelServiceImpl.searchSkcTagCategoryRel(dataQuery);
     result.runDataHandle(new ResultDataHandle() {
     @Override public void handle(Map<String, Object> row) {
     row.put("isLeaf", skcTagCategoryRelServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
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

     @PreAuthorize("@farmAction.has('skcTagCategoryRel.move')")
     @PostMapping("/move") public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
     skcTagCategoryRelServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
     }
     */

    /**[tree：树形结构使用]
     * 自动设置排序
     *
     * @param ids
     * @return

     @PreAuthorize("@farmAction.has('skcTagCategoryRel.autosort')")
     @PostMapping("/autosort") public FarmResponseResult autosort(@RequestBody List<String> ids) {
     skcTagCategoryRelServiceImpl.autoSort(ids);
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
     }*/


    /**
     * 添加数据
     *
     * @param tagcategory
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTagCategoryRel.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@RequestBody BindTagCategoryDto tagcategory) {
        for (String tagid : tagcategory.getTagids()) {
            skcTagCategoryRelServiceImpl.bind(tagid, tagcategory.getCategoryId());
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 修改数据
     *
     * @param id
     * @param skcTagCategoryRelDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTagCategoryRel.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody SkcTagCategoryRelDto skcTagCategoryRelDto) {
        skcTagCategoryRelDto.setId(id);
        skcTagCategoryRelServiceImpl.editSkcTagCategoryRelEntity(FarmBeanUtils.copyProperties(skcTagCategoryRelDto, new SkcTagCategoryRel()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTagCategoryRel.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        skcTagCategoryRelServiceImpl.delSkcTagCategoryRel(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('skcTagCategoryRel.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            skcTagCategoryRelServiceImpl.delSkcTagCategoryRel(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTagCategoryRel.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        SkcTagCategoryRel skcTagCategoryRel = skcTagCategoryRelServiceImpl.getSkcTagCategoryRelById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(skcTagCategoryRel, new SkcTagCategoryRelDto()));
    }
}
