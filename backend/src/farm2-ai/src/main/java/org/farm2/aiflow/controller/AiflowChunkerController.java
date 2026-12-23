package org.farm2.aiflow.controller;

import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.model.SkcChunk;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.dto.ChunkTestDto;
import org.farm2.aiflow.dto.ChunkerImpleDto;
import org.farm2.aiflow.service.FarmChunkFaceInter;
import org.farm2.auth.dto.KeyValueDto;
import org.farm2.base.elementplus.Icons;
import org.farm2.aiflow.domain.AiflowChunker;
import org.farm2.aiflow.dto.AiflowChunkerDto;
import org.farm2.aiflow.service.AiflowChunkerServiceInter;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.json.FarmJsons;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.web.dto.IdDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 素材切片器
 *
 * @author cbtg自动生成  2026-3-4 17:37:36
 */
@Slf4j
@RestController
@RequestMapping("/api/aiflowchunker")
public class AiflowChunkerController {
    @Autowired
    private AiflowChunkerServiceInter aiflowChunkerServiceImpl;
    @Autowired
    private FarmChunkFaceInter farmChunkFaceImpl;
    /**
     * 后台管理任务池（有界，AiExecutorConfig 集中管理；满时拒绝并提示重试）
     */
    @Autowired
    @Qualifier("aiTaskExecutor")
    private ThreadPoolExecutor aiTaskExecutor;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunker.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = aiflowChunkerServiceImpl.searchAiflowChunker(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    @PreAuthorize("@farmAction.has('aiflowChunker.edit')")
    @PostMapping("/toggleStatus")
    public FarmResponseResult toggleStatus(@RequestBody IdDto id) {
        aiflowChunkerServiceImpl.toggleStatus(id.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    @PreAuthorize("@farmAction.has('aiflowChunker.query')")
    @PostMapping("/runTest")
    public FarmResponseResult toggleStatus(@RequestBody ChunkTestDto testData) {
        FarmProcessKey key = new FarmProcessKey(FarmUUID.getUUID32(), FarmProcessTypeEnum.NONE);
        FarmProcessUtils.setProcess(key, 0, "开始测试切片策略");
        try {
            aiTaskExecutor.submit(() -> {
                try {
                    List<SkcChunk> chunks = farmChunkFaceImpl.runTest(testData, key);
                    for (SkcChunk chunk : chunks) {
                        // 清理 embedding 二进制，减小 JSON 响应体（历史曾借 summary 字段附"X位向量"调试串，
                        // LLMEnhancedChunker 已删除后该调试无意义，一并去除）
                        if (chunk.getEmbedding() != null && chunk.getEmbedding().length > 0) {
                            chunk.setEmbedding(new byte[0]);
                        }
                    }
                    FarmProcessUtils.setProcessEnd(key, FarmJsons.toFormatJson(chunks));
                } catch (Exception e) {
                    log.error(e.getMessage(), e);
                    FarmProcessUtils.setProcessEnd(key, e.getMessage());
                }
            });
        } catch (RejectedExecutionException e) {
            FarmProcessUtils.setProcessEnd(key, "系统繁忙，请稍后重试");
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "系统繁忙，请稍后重试");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, key);
    }


    /**
     * 获得切片器实现类定义
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunker.query')")
    @PostMapping("/chunkerConfigs")
    public FarmResponseResult chunkerConfigs(@RequestBody DataQueryDto query) {
        List<ChunkerImpleDto> configs = aiflowChunkerServiceImpl.getChunkerImpls();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, configs);
    }

    @PreAuthorize("@farmAction.has('aiflowChunker.query')")
    @PostMapping("/loadAllVars")
    public FarmResponseResult loadAllVars(@RequestBody KeyValueDto info) {
        //加载流程上下文中的变量
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, List.of());
    }

    /**
     * 获得切片器配置项
     *
     * @param info
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunker.query')")
    @PostMapping("/loadFields")
    public FarmResponseResult loadFields(@RequestBody KeyValueDto info) {
        String modelType = info.getKey();
        String chunkerId = info.getVal();
        List<ChunkerImpleDto> configs = aiflowChunkerServiceImpl.getChunkerImpls();
        List<JsonParamFieldModel> fields = new ArrayList<>();
        if (chunkerId != null) {
            fields = aiflowChunkerServiceImpl.getParams(chunkerId);
        }
        if (fields.isEmpty()) {
            ChunkerImpleDto config = configs.stream()
                    .filter(node -> node.getModelKey().equals(modelType))
                    .findFirst()
                    .orElse(null);
            if (config != null) {
                fields = config.getParams();
            }
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, fields);
    }

    @PreAuthorize("@farmAction.has('aiflowChunker.query')")
    @PostMapping("/saveFields")
    public FarmResponseResult saveFields(@RequestBody KeyValueDto info) {
        String modelType = info.getKey();
        String chunkerId = info.getVal();
        String json = info.getNote();
        if (StringUtils.isNotBlank(chunkerId)) {
            aiflowChunkerServiceImpl.saveJson(chunkerId, json);
        } else {
            AiflowChunker chunker = aiflowChunkerServiceImpl.createAiflowChunker(modelType, json);
            chunkerId = chunker.getId();
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, "NONE", chunkerId);
    }

    /**
     * 添加数据
     *
     * @param aiflowChunkerDto
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunker.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody AiflowChunkerDto aiflowChunkerDto) {
        AiflowChunker aiflowChunker = aiflowChunkerServiceImpl.insertAiflowChunkerEntity(FarmBeanUtils.copyProperties(aiflowChunkerDto, new AiflowChunker()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, aiflowChunker.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param aiflowChunkerDto
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunker.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody AiflowChunkerDto aiflowChunkerDto) {
        aiflowChunkerDto.setId(id);
        aiflowChunkerServiceImpl.editAiflowChunkerEntity(FarmBeanUtils.copyProperties(aiflowChunkerDto, new AiflowChunker()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunker.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        aiflowChunkerServiceImpl.delAiflowChunker(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('aiflowChunker.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            aiflowChunkerServiceImpl.delAiflowChunker(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunker.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        AiflowChunker aiflowChunker = aiflowChunkerServiceImpl.getAiflowChunkerById(id);
        AiflowChunkerDto dto = FarmBeanUtils.copyProperties(aiflowChunker, new AiflowChunkerDto());
        dto.setParaFieldModels(aiflowChunkerServiceImpl.getParams(id));
        return new FarmResponseResult(FarmResponseCode.SUCESS, dto);
    }
}
