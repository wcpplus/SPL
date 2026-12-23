package org.farm2.skc.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.skc.domain.SkcKnowType;
import org.farm2.skc.dto.SkcKnowTypeDto;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcKnowTypeServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmSqls;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

/**知识分类
 * @author cbtg自动生成  2025-4-1 16:11:08
 */
@RestController
@RequestMapping("/api/skcknowtype")
public class SkcKnowTypeController {
    @Autowired
    private SkcKnowTypeServiceInter skcKnowTypeServiceImpl;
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
    @PreAuthorize("@farmAction.has('skcTypeKnow.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        String val = (String) dataQuery.getRuleValue("KNOWIDS");
        dataQuery.removeRule("KNOWIDS");
        if (StringUtils.isNotBlank(val)) {
            dataQuery.addRule(new WhereInRule("KNOWID", Arrays.stream(val.split("_")).collect(Collectors.toSet())));
        }
        //dataQuery.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (B.TITLE like ? or C.NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = skcKnowTypeServiceImpl.searchSkcTypeKnow(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**[tree：树形结构使用]
     * 条件查询(树形结构)
     *
     * @param query
     * @return
    @PreAuthorize("@farmAction.has('skcTypeKnow.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (USERKEY like ?)", FarmDbLikeModel.ALL);
        if(!dataQuery.hasRules()){
            dataQuery.addRule(new DBRule("PARENTID","NONE","="));
        }
        DataResult result = skcTypeKnowServiceImpl.searchSkcTypeKnow(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", skcTypeKnowServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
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

    @PreAuthorize("@farmAction.has('skcTypeKnow.query')")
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
            node.put("NAME", "知识分类");
            node.put("isLeaf", skcTypeKnowServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
            list.add(node);
            DataResult result = new DataResult(list, 1);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
         DataResult result = skcTypeKnowServiceImpl.searchSkcTypeKnow(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", skcTypeKnowServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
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

    @PreAuthorize("@farmAction.has('skcTypeKnow.move')")
    @PostMapping("/move")
    public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
        skcTypeKnowServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }
       */

      /**[tree：树形结构使用]
     * 自动设置排序
     *
     * @param ids
     * @return

    @PreAuthorize("@farmAction.has('skcTypeKnow.autosort')")
    @PostMapping("/autosort")
    public FarmResponseResult autosort(@RequestBody List<String> ids) {
        skcTypeKnowServiceImpl.autoSort(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }*/



    /**
     * 添加数据
     *
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTypeKnow.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody IdAndIdsDto ids) {
        //目标分类和知识本身都需要管理权
        skcPermissionServiceImpl.checkCurrentUserTypeMngPop(ids.getId());
        for (String knowId : ids.getIds()) {
            skcPermissionServiceImpl.checkCurrentUserKnowMngPop(knowId);
            List<String> typeids = new ArrayList<>();
            typeids.addAll(skcKnowTypeServiceImpl.getKnowTypeIds(knowId));
            typeids.add(ids.getId());
            skcKnowTypeServiceImpl.bindKnowTypes(knowId, typeids);
            //绑定分类会影响分块策略选举（此独立绑定入口没有知识编辑事件可借），触发知识更新事件重建切片
            Farm2Events.builder(F2EObjectT.KNOW, knowId, F2EActionT.UPDATE).emit();
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**修改数据
     * @param id
     * @param skcTypeKnowDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTypeKnow.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody SkcKnowTypeDto skcTypeKnowDto) {
        skcTypeKnowDto.setId(id);
        skcKnowTypeServiceImpl.editSkcTypeKnowEntity(FarmBeanUtils.copyProperties(skcTypeKnowDto, new SkcKnowType()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**删除数据
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTypeKnow.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        checkRelationKnowMngPop(id);
        skcKnowTypeServiceImpl.delSkcTypeKnow(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('skcTypeKnow.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            checkRelationKnowMngPop(id);
            skcKnowTypeServiceImpl.delSkcTypeKnow(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 解绑知识-分类关系前，校验当前用户对关系所属知识的管理权
     */
    private void checkRelationKnowMngPop(String relationId) {
        SkcKnowType relation = skcKnowTypeServiceImpl.getSkcTypeKnowById(relationId);
        if (relation != null) {
            skcPermissionServiceImpl.checkCurrentUserKnowMngPop(relation.getKnowid());
        }
    }

    /**数据浏览
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcTypeKnow.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        SkcKnowType skcTypeKnow = skcKnowTypeServiceImpl.getSkcTypeKnowById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(skcTypeKnow, new SkcKnowTypeDto()));
    }
}
