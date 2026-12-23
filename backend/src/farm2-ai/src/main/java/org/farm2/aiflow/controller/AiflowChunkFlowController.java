package org.farm2.aiflow.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.auth.dto.KeyValueDto;
import org.farm2.base.elementplus.Icons;
import org.farm2.aiflow.domain.AiflowChunkFlow;
import org.farm2.aiflow.dto.AiflowChunkFlowDto;
import org.farm2.aiflow.service.AiflowChunkFlowServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.web.dto.IdDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 分块策略
 *
 * @author cbtg自动生成  2026-3-8 11:38:09
 */
@RestController
@RequestMapping("/api/aiflowchunkflow")
public class AiflowChunkFlowController {
    @Autowired
    private AiflowChunkFlowServiceInter aiflowChunkFlowServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunkFlow.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = aiflowChunkFlowServiceImpl.searchAiflowChunkFlow(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                String model = (String) row.get("MODEL");
                if ("KNOW".equals(model)) {
                    row.put("MODEL", "知识");
                }
                if ("FQA".equals(model)) {
                    row.put("MODEL", "问答");
                }
                if ("FILE".equals(model)) {
                    row.put("MODEL", "附件");
                }
                if ("SYS_ALL".equals(model)) {
                    row.put("MODEL", "~全部~");
                }
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    @PreAuthorize("@farmAction.has('aiflowChunker.edit')")
    @PostMapping("/saveFlowJson")
    public FarmResponseResult saveFlowJson(@RequestBody KeyValueDto flowjson) {
        aiflowChunkFlowServiceImpl.saveFlowJson(flowjson.getKey(), flowjson.getVal());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    @PreAuthorize("@farmAction.has('aiflowChunker.query')")
    @PostMapping("/getFlow")
    public FarmResponseResult getFlow(@RequestBody IdDto id) {
        AiflowChunkFlow chunkFlow = aiflowChunkFlowServiceImpl.getAiflowChunkFlowById(id.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, chunkFlow);
    }

    @PreAuthorize("@farmAction.has('aiflowChunkFlow.edit')")
    @PostMapping("/toggleStatus")
    public FarmResponseResult toggleStatus(@RequestBody IdDto id) {
        aiflowChunkFlowServiceImpl.toggleStatus(id.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 添加数据
     *
     * @param aiflowChunkFlowDto
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunkFlow.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody AiflowChunkFlowDto aiflowChunkFlowDto) {
        AiflowChunkFlow aiflowChunkFlow = aiflowChunkFlowServiceImpl.insertAiflowChunkFlowEntity(FarmBeanUtils.copyProperties(aiflowChunkFlowDto, new AiflowChunkFlow()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, aiflowChunkFlow.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param aiflowChunkFlowDto
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunkFlow.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody AiflowChunkFlowDto aiflowChunkFlowDto) {
        aiflowChunkFlowDto.setId(id);
        aiflowChunkFlowServiceImpl.editAiflowChunkFlowEntity(FarmBeanUtils.copyProperties(aiflowChunkFlowDto, new AiflowChunkFlow()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunkFlow.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        aiflowChunkFlowServiceImpl.delAiflowChunkFlow(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('aiflowChunkFlow.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            aiflowChunkFlowServiceImpl.delAiflowChunkFlow(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunkFlow.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        AiflowChunkFlow aiflowChunkFlow = aiflowChunkFlowServiceImpl.getAiflowChunkFlowById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(aiflowChunkFlow, new AiflowChunkFlowDto()));
    }
}
