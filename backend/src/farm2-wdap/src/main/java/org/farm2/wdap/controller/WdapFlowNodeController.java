package org.farm2.wdap.controller;

import jakarta.validation.Valid;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.wdap.domain.WdapFlowNode;
import org.farm2.wdap.dto.WdapFlowNodeDto;
import org.farm2.wdap.service.WdapFlowNodeServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**流程节点 
 * @author cbtg自动生成  2025-1-21 22:39:41 
 */
@RestController
@RequestMapping("/api/wdapflownode")
public class WdapFlowNodeController {
    @Autowired
    private WdapFlowNodeServiceInter wdapFlowNodeServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('wdapFlowNode.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = wdapFlowNodeServiceImpl.searchWdapFlowNode(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }
    
    /**
     * 添加数据
     *
     * @param wdapFlowNodeDto
     * @return
     */
    @PreAuthorize("@farmAction.has('wdapFlowNode.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody WdapFlowNodeDto wdapFlowNodeDto) {
        WdapFlowNode wdapFlowNode = wdapFlowNodeServiceImpl.insertWdapFlowNodeEntity(FarmBeanUtils.copyProperties(wdapFlowNodeDto, new WdapFlowNode()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, wdapFlowNode.getId());
    }

    /**修改数据
     * @param id
     * @param wdapFlowNodeDto
     * @return
     */
    @PreAuthorize("@farmAction.has('wdapFlowNode.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id,@RequestBody WdapFlowNodeDto wdapFlowNodeDto) {
        WdapFlowNode node = wdapFlowNodeServiceImpl.getWdapFlowNodeById(id);
        node.setTimeout(wdapFlowNodeDto.getTimeout());
        wdapFlowNodeServiceImpl.editWdapFlowNodeEntity(node);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**删除数据
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('wdapFlowNode.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        wdapFlowNodeServiceImpl.delWdapFlowNode(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('wdapFlowNode.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            wdapFlowNodeServiceImpl.delWdapFlowNode(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**数据浏览
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('wdapFlowNode.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        WdapFlowNode wdapFlowNode = wdapFlowNodeServiceImpl.getWdapFlowNodeById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(wdapFlowNode, new WdapFlowNodeDto()));
    }
}
