package org.farm2.skc.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.elementplus.Icons;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.domain.SkcKnowVersion;
import org.farm2.skc.dto.SkcKnowVersionDto;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcKnowVersionServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.db.ResultDataHandle;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**知识版本 
 * @author cbtg自动生成  2025-2-4 12:17:07 
 */
@RestController
@RequestMapping("/api/skcknowversion")
public class SkcKnowVersionController {
    @Autowired
    private SkcKnowVersionServiceInter skcKnowVersionServiceImpl;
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
    @PreAuthorize("@farmAction.has('skcKnowVersion.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        String knowid = (String) dataQuery.getRuleValue("KNOWID");
        SkcKnow know = null;
        if (StringUtils.isNotBlank(knowid)) {
            know = skcKnowServiceImpl.getSkcKnowById(knowid);
        }
        SkcKnow finalKnow = know;
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (TITLE like ? or PCONTENT like ?)", FarmDbLikeModel.ALL);
        DataResult result = skcKnowVersionServiceImpl.searchSkcKnowVersion(dataQuery);
        //result.runDictionary("2:归档", "STATE");
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                if (finalKnow != null) {
                    if (row.get("ID").equals(finalKnow.getVersionid())) {
                        row.put("STATE", "1");
                    }
                }
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }
    
    /**[tree：树形结构使用]
     * 条件查询(树形结构)
     *
     * @param query
     * @return 
    @PreAuthorize("@farmAction.has('skcKnowVersion.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like '%?%')");
        if(!dataQuery.hasRules()){
            dataQuery.addRule(new DBRule("PARENTID","NONE","="));
        }
        DataResult result = skcKnowVersionServiceImpl.searchSkcKnowVersion(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", skcKnowVersionServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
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
     
    @PreAuthorize("@farmAction.has('skcKnowVersion.query')")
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
            node.put("NAME", "知识版本");
            node.put("isLeaf", skcKnowVersionServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
            list.add(node);
            DataResult result = new DataResult(list, 1);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
         DataResult result = skcKnowVersionServiceImpl.searchSkcKnowVersion(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", skcKnowVersionServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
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
  
    @PreAuthorize("@farmAction.has('skcKnowVersion.move')")
    @PostMapping("/move")
    public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
        skcKnowVersionServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }
       */

      /**[tree：树形结构使用]
     * 自动设置排序
     *
     * @param ids
     * @return
     
    @PreAuthorize("@farmAction.has('skcKnowVersion.autosort')")
    @PostMapping("/autosort")
    public FarmResponseResult autosort(@RequestBody List<String> ids) {
        skcKnowVersionServiceImpl.autoSort(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }*/



    /**
     * 添加数据
     *
     * @param skcKnowVersionDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowVersion.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody SkcKnowVersionDto skcKnowVersionDto) {
        skcPermissionServiceImpl.checkCurrentUserKnowMngPop(skcKnowVersionDto.getKnowid());
        SkcKnowVersion skcKnowVersion = skcKnowVersionServiceImpl.insertSkcKnowVersionEntity(FarmBeanUtils.copyProperties(skcKnowVersionDto, new SkcKnowVersion()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, skcKnowVersion.getId());
    }

    /**修改数据
     * @param id
     * @param skcKnowVersionDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowVersion.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody SkcKnowVersionDto skcKnowVersionDto) {
        checkVersionKnowMngPop(id);
        skcKnowVersionDto.setId(id);
        skcKnowVersionServiceImpl.editSkcKnowVersionEntity(FarmBeanUtils.copyProperties(skcKnowVersionDto, new SkcKnowVersion()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**删除数据
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowVersion.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        checkVersionKnowMngPop(id);
        skcKnowVersionServiceImpl.delSkcKnowVersion(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('skcKnowVersion.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            checkVersionKnowMngPop(id);
            skcKnowVersionServiceImpl.delSkcKnowVersion(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 操作版本前，校验当前用户对版本所属知识的管理权
     */
    private void checkVersionKnowMngPop(String versionId) {
        SkcKnowVersion knowVersion = skcKnowVersionServiceImpl.getSkcKnowVersionById(versionId);
        if (knowVersion != null) {
            skcPermissionServiceImpl.checkCurrentUserKnowMngPop(knowVersion.getKnowid());
        }
    }

    /**数据浏览
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcKnowVersion.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        SkcKnowVersion skcKnowVersion = skcKnowVersionServiceImpl.getSkcKnowVersionById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(skcKnowVersion, new SkcKnowVersionDto()));
    }
}
