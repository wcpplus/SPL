package org.farm2.skc.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.domain.SkcKnowTag;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.dto.SkcKnowTagDto;
import org.farm2.skc.dto.SkcTagTypeSortDto;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcKnowTagServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.FarmSqls;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.web.dto.IdsAndIdsDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

/**知识标签 
 * @author cbtg自动生成  2025-2-11 15:16:30 
 */
@RestController
@RequestMapping("/api/skcknowtag")
public class SkcKnowTagController {
    @Autowired
    private SkcKnowTagServiceInter skcKnowTagServiceImpl;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowTag.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (A.TITLE like ?)", FarmDbLikeModel.ALL);
        String val = (String) dataQuery.getRuleValue("KNOWIDS");
        dataQuery.removeRule("KNOWIDS");
        if (StringUtils.isNotBlank(val)) {
            dataQuery.addRule(new WhereInRule("KNOWID", Arrays.stream(val.split("_")).collect(Collectors.toSet())));
        }
        DataResult result = skcKnowTagServiceImpl.searchSkcKnowTag(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }


    /**
     * 将自定义转为系统标签
     *
     * @param ids
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowTag.toSystag')")
    @PostMapping("/toSystag")
    public FarmResponseResult makeSysTag(@RequestBody IdAndIdsDto ids) {
        skcTagServiceImpl.toSystag(ids.getIds());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }


    /**
     * 知识标签替换
     *
     * @param ids
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowTag.replaceTag')")
    @PostMapping("/replaceTag")
    public FarmResponseResult replaceTag(@RequestBody IdAndIdsDto ids) {
        skcTagServiceImpl.replaceTags(ids.getIds(), ids.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }


    /**
     * 格式化全部标签，删除失效的系统标签,转换已经注册的自定义标签为系统标签
     *
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowTag.reFormatAllKnow')")
    @PostMapping("/reFormatAllKnow")
    public FarmResponseResult reFormatAllKnow() {
        Map<String, String> keyMap = new HashMap<>();
        FarmProcessKey key = skcTagServiceImpl.reFormatAllKnow();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, key);
    }




    /**[tree：树形结构使用]
     * 条件查询(树形结构)
     *
     * @param query
     * @return 
    @PreAuthorize("@farmAction.has('skcKnowTag.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        if(!dataQuery.hasRules()){
            dataQuery.addRule(new DBRule("PARENTID","NONE","="));
        }
        DataResult result = skcKnowTagServiceImpl.searchSkcKnowTag(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", skcKnowTagServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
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
     
    @PreAuthorize("@farmAction.has('skcKnowTag.query')")
    @PostMapping("/tree")
    public FarmResponseResult treeload(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setPageSizeAll();
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        Object parentid = dataQuery.getRuleValue("PARENTID");
        if (parentid == null || StringUtils.isBlank(parentid.toString())) {
            List<Map<String, Object>> list = new ArrayList<>();
            Map<String, Object> node = new HashMap<>();
            node.put("ID", "NONE");
            node.put("value", "NONE");
            node.put("ICON", Icons.HomeFilled.getSvg());
            node.put("NAME", "知识标签");
            node.put("isLeaf", skcKnowTagServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
            list.add(node);
            DataResult result = new DataResult(list, 1);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
         DataResult result = skcKnowTagServiceImpl.searchSkcKnowTag(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", skcKnowTagServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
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
  
    @PreAuthorize("@farmAction.has('skcKnowTag.move')")
    @PostMapping("/move")
    public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
        skcKnowTagServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }
       */

      /**[tree：树形结构使用]
     * 自动设置排序
     *
     * @param ids
     * @return
     
    @PreAuthorize("@farmAction.has('skcKnowTag.autosort')")
    @PostMapping("/autosort")
    public FarmResponseResult autosort(@RequestBody List<String> ids) {
        skcKnowTagServiceImpl.autoSort(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }*/



    /**
     * 添加数据
     *
     * @param skcKnowTagDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowTag.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody IdsAndIdsDto skcKnowTagDto) {
        for (String knowId : skcKnowTagDto.getIds2()) {
            skcPermissionServiceImpl.checkCurrentUserKnowMngPop(knowId);
        }
        List<SkcKnow> knows = skcKnowTagDto.getIds2().stream().map(knowId -> skcKnowServiceImpl.getSkcKnowById(knowId)).toList();
        List<WebTagDto> tags = skcKnowTagDto.getIds1().stream().map(tagId -> {
            SkcTag tag = skcTagServiceImpl.getSkcTagById(tagId);
            return new WebTagDto("2", tag.getName(), tag.getTagkey());
        }).toList();
        for (SkcKnow know : knows) {
            skcKnowServiceImpl.bindTags(know, tags,false);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**修改数据
     * @param id
     * @param skcKnowTagDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowTag.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody SkcKnowTagDto skcKnowTagDto) {
        skcKnowTagDto.setId(id);
        skcKnowTagServiceImpl.editSkcKnowTagEntity(FarmBeanUtils.copyProperties(skcKnowTagDto, new SkcKnowTag()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**删除数据
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowTag.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        checkTagKnowMngPop(id);
        skcKnowTagServiceImpl.delSkcKnowTag(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('skcKnowTag.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            checkTagKnowMngPop(id);
            skcKnowTagServiceImpl.delSkcKnowTag(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 解绑知识-标签关系前，校验当前用户对关系所属知识的管理权
     */
    private void checkTagKnowMngPop(String relationId) {
        SkcKnowTag relation = skcKnowTagServiceImpl.getSkcKnowTagById(relationId);
        if (relation != null) {
            skcPermissionServiceImpl.checkCurrentUserKnowMngPop(relation.getKnowid());
        }
    }

    /**数据浏览
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowTag.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        SkcKnowTag skcKnowTag = skcKnowTagServiceImpl.getSkcKnowTagById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(skcKnowTag, new SkcKnowTagDto()));
    }


    /**
     * 修改分类排序
     *
     * @param sort
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowTag.sort')")
    @PostMapping("/sort")
    public FarmResponseResult sortType(@RequestBody SkcTagTypeSortDto sort) {
        SkcTag tag = skcTagServiceImpl.getTagByNameOrKey(sort.getTagKey());
        if (tag == null) {
            throw new RuntimeException("当前系统标签不存在：" + sort.getTagKey());
        }
        skcKnowTagServiceImpl.sortKnow(sort.getId(), sort.getIsUpSort(), tag.getTagkey());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

}
