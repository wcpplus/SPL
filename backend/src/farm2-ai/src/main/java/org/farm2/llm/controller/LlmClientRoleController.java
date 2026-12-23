package org.farm2.llm.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.elementplus.Icons;
import org.farm2.llm.domain.LlmClientRole;
import org.farm2.llm.dto.LlmClientRoleDto;
import org.farm2.llm.service.LlmClientRoleServiceInter;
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

/**模型角色 
 * @author cbtg自动生成  2025-3-5 11:20:07 
 */
@RestController
@RequestMapping("/api/llmclientrole")
public class LlmClientRoleController {
    @Autowired
    private LlmClientRoleServiceInter llmClientRoleServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClientRole.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
      //  dataQuery.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = llmClientRoleServiceImpl.searchLlmClientRole(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }
    
    
    
    
    

    /**
     * 添加数据
     *
     * @param llmClientRoleDto
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClientRole.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody LlmClientRoleDto llmClientRoleDto) {
        LlmClientRole llmClientRole = llmClientRoleServiceImpl.insertLlmClientRoleEntity(FarmBeanUtils.copyProperties(llmClientRoleDto, new LlmClientRole()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, llmClientRole.getId());
    }

    /**修改数据
     * @param id
     * @param llmClientRoleDto
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClientRole.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody LlmClientRoleDto llmClientRoleDto) {
        llmClientRoleDto.setId(id);
        llmClientRoleServiceImpl.editLlmClientRoleEntity(FarmBeanUtils.copyProperties(llmClientRoleDto, new LlmClientRole()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**删除数据
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClientRole.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        llmClientRoleServiceImpl.delLlmClientRole(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('llmClientRole.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            llmClientRoleServiceImpl.delLlmClientRole(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**数据浏览
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClientRole.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        LlmClientRole llmClientRole = llmClientRoleServiceImpl.getLlmClientRoleById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(llmClientRole, new LlmClientRoleDto()));
    }
}
