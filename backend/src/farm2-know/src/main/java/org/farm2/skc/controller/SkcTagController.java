package org.farm2.skc.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.skc.domain.SkcTagCategory;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.dto.SkcTagCategoryDto;
import org.farm2.skc.dto.SkcTagDto;
import org.farm2.skc.enums.FarmTagLevelEnum;
import org.farm2.skc.service.SkcTagCategoryServiceInter;
import org.farm2.skc.service.SkcTagCategoryRelServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**系统标签 
 * @author cbtg自动生成  2025-2-11 15:32:01 
 */
@RestController
@RequestMapping("/api/skctag")
public class SkcTagController {
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcTagCategoryRelServiceInter skcTagCategoryRelServiceImpl;
    @Autowired
    private SkcTagCategoryServiceInter skcTagCategoryServiceImpl;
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
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ? OR NOTE like ?)", FarmDbLikeModel.ALL);
        if (StringUtils.isNotBlank((String) dataQuery.getRuleValue("CATEGORYID"))) {
            String categoryId = (String) dataQuery.getRuleValue("CATEGORYID");
            dataQuery.removeRule("CATEGORYID");
            Set<String> tagids = skcTagCategoryRelServiceImpl.getCategoryTagIds(categoryId, 100);
            dataQuery.addRule(new WhereInRule("ID", tagids));
        }
        DataResult result = skcTagServiceImpl.searchSkcTag(dataQuery);
        //批量加载本页标签的归属类别，用于展示"标签类别"与"标签分级"（避免逐行查询）
        Set<String> pageTagIds = result.getData().stream().map(row -> (String) row.get("ID")).collect(Collectors.toSet());
        Map<String, List<SkcTagCategoryDto>> tagCategoryMap = skcTagServiceImpl.getCategorysByTagIds(pageTagIds);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                String tagid = (String) row.get("ID");
                row.put("TYPENUM", skcTagServiceImpl.getBindTypeNum(tagid));
                List<SkcTagCategoryDto> categorys = tagCategoryMap.getOrDefault(tagid, List.of());
                row.put("CATEGORYNUM", categorys.size());
                row.put("CATEGORYNAMES", categorys.stream().map(SkcTagCategoryDto::getName).collect(Collectors.joining("、")));
                //标签分级：取已分级类别中优先级最高者（领域>实体>场景>管理），规则与 resolveTagLevel 一致
                FarmTagLevelEnum bestLevel = null;
                for (SkcTagCategoryDto category : categorys) {
                    FarmTagLevelEnum level = FarmTagLevelEnum.parse(category.getTaglevel());
                    if (level != null && (bestLevel == null || level.getPriority() < bestLevel.getPriority())) {
                        bestLevel = level;
                    }
                }
                row.put("TAGLEVEL", bestLevel == null ? "" : bestLevel.name());
            }
        });
        //刷新系统分类缓存
        Farm2Events.builder(F2EObjectT.TAG, "ALL", F2EActionT.REFRESH).emit();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }
    
    /**[tree：树形结构使用]
     * 条件查询(树形结构)
     *
     * @param query
     * @return 
    @PreAuthorize("@farmAction.has('skcTag.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like '%?%')");
        if(!dataQuery.hasRules()){
            dataQuery.addRule(new DBRule("PARENTID","NONE","="));
        }
        DataResult result = skcTagServiceImpl.searchSkcTag(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", skcTagServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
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
     
    @PreAuthorize("@farmAction.has('skcTag.query')")
    @PostMapping("/tree")
    public FarmResponseResult treeload(@RequestBody DataQueryDto query) {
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
            node.put("NAME", "系统标签");
            node.put("isLeaf", skcTagServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
            list.add(node);
            DataResult result = new DataResult(list, 1);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
         DataResult result = skcTagServiceImpl.searchSkcTag(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", skcTagServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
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
  
    @PreAuthorize("@farmAction.has('skcTag.move')")
    @PostMapping("/move")
    public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
        skcTagServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }
       */

      /**[tree：树形结构使用]
     * 自动设置排序
     *
     * @param ids
     * @return
       */
    @PreAuthorize("@farmAction.has('skcTag.autosort')")
    @PostMapping("/autosort")
    public FarmResponseResult autosort(@RequestBody List<String> ids) {
        skcTagServiceImpl.autoSort(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }



    /**
     * 添加数据
     *
     * @param skcTagDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTag.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody SkcTagDto skcTagDto) {
        SkcTag skcTag = skcTagServiceImpl.insertSkcTagEntity(FarmBeanUtils.copyProperties(skcTagDto, new SkcTag()));

        if (StringUtils.isNotBlank(skcTagDto.getCategoryId())) {
            SkcTagCategory category = skcTagCategoryServiceImpl.getSkcTagCategoryById(skcTagDto.getCategoryId());
            skcTagCategoryRelServiceImpl.bind(skcTag.getId(), category.getId());
        }


        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, skcTag.getId());
    }


    @PreAuthorize("@farmAction.has('skcTag.more')")
    @PostMapping("/more")
    public FarmResponseResult moreSubmit(@RequestBody SkcTagDto skcTagDto) {
        String tags = skcTagDto.getNote();
        tags = tags.replace("，", ",")
                .replace("、", ",")
                .replace(" ", ",")
                .replace("\r\n", ",") // Windows 换行
                .replace("\n", ",")   // Unix/Linux/macOS 换行
                .replace("\r", ",");  // 旧 Mac 换行（可选）
        int maxSize = 20;
        for (String tag : tags.split(",")) {
            if (tag.length() > maxSize) {
                throw new RuntimeException("批量创建标签时，名称不超过" + maxSize + "个字符");
            }
        }
        int sort = 1;
        for (String tag : tags.split(",")) {
            tag = tag.trim();
            if (StringUtils.isNotBlank(tag)) {
                SkcTag existTag = skcTagServiceImpl.getTagsByName(tag);
                if (existTag == null) {
                    SkcTag skcTag = new SkcTag();
                    skcTag.setName(tag);
                    skcTag.setTagkey(FarmStringUtils.convertToPinyin(tag));
                    skcTag.setState("1");
                    skcTag.setSortcode(sort++);
                    skcTagServiceImpl.insertSkcTagEntity(skcTag);
                    if (StringUtils.isNotBlank(skcTagDto.getCategoryId())) {
                        SkcTagCategory category = skcTagCategoryServiceImpl.getSkcTagCategoryById(skcTagDto.getCategoryId());
                        skcTagCategoryRelServiceImpl.bind(skcTag.getId(), category.getId());
                    }
                } else {
                    SkcTagCategory category = skcTagCategoryServiceImpl.getSkcTagCategoryById(skcTagDto.getCategoryId());
                    skcTagCategoryRelServiceImpl.bind(existTag.getId(), category.getId());
                }
            }
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }




    /**修改数据
     * @param id
     * @param skcTagDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTag.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody SkcTagDto skcTagDto) {
        skcTagDto.setId(id);
        skcTagServiceImpl.editSkcTagEntity(FarmBeanUtils.copyProperties(skcTagDto, new SkcTag()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**删除数据
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTag.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        skcTagServiceImpl.delSkcTag(id);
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
            skcTagServiceImpl.delSkcTag(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**数据浏览
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTag.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        SkcTag skcTag = skcTagServiceImpl.getSkcTagById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(skcTag, new SkcTagDto()));
    }
}
