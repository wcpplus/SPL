package org.farm2.aiflow.controller;

import jakarta.validation.Valid;
import org.farm2.aiflow.app.model.SkcChunkIndexDoc;
import org.farm2.aiflow.app.search.model.RagQuery;
import org.farm2.aiflow.service.FarmChunkFaceInter;
import org.farm2.aiflow.service.FarmChunkIndexInter;
import org.farm2.aiflow.domain.AiflowChunkInfo;
import org.farm2.aiflow.dto.AiflowChunkInfoDto;
import org.farm2.aiflow.dto.ChunkEmbedDto;
import org.farm2.aiflow.service.AiflowChunkInfoServiceInter;
import org.farm2.aiflow.service.FarmReChunkInter;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.dto.KeyValueDto;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.search.api.dto.SearchDto;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 素材切片信息
 *
 * @author cbtg自动生成  2026-3-6 11:56:23
 */
@RestController
@RequestMapping("/api/aiflowchunkinfo")
public class AiflowChunkInfoController {
    @Autowired
    private AiflowChunkInfoServiceInter aiflowChunkInfoServiceImpl;
    @Autowired
    private FarmChunkIndexInter farmChunkIndexImpl;
    @Autowired
    private FarmChunkFaceInter farmChunkFaceImpl;
    @Autowired
    private FarmReChunkInter farmReChunkFaceImpl;
    /**
     * 后台管理任务池（有界，AiExecutorConfig 集中管理；满时拒绝并提示重试）
     */
    @Autowired
    @Qualifier("aiTaskExecutor")
    private ThreadPoolExecutor aiTaskExecutor;

    @PreAuthorize("@farmAction.has('aiflowChunkInfo.query')")
    @PostMapping("/reRagIndex")
    public FarmResponseResult reRagIndex() {
        FarmProcessUtils.setProcess("reRagIndex", FarmProcessTypeEnum.CONVERT_INDEX, 1, "开始重建RAG索引");
        try {
            aiTaskExecutor.submit(() -> {
                farmChunkIndexImpl.reIndexAll(new FarmProcessKey("reRagIndex", FarmProcessTypeEnum.CONVERT_INDEX));
            });
        } catch (RejectedExecutionException e) {
            FarmProcessUtils.setProcessEnd(new FarmProcessKey("reRagIndex", FarmProcessTypeEnum.CONVERT_INDEX), "系统繁忙，请稍后重试");
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "系统繁忙，请稍后重试");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    @PreAuthorize("@farmAction.has('aiflowChunkInfo.query')")
    @PostMapping("/reRagChunk")
    public FarmResponseResult reRagChunk(@RequestBody KeyValueDto key) {
        FarmProcessUtils.setProcess("reRagChunk", FarmProcessTypeEnum.CONVERT_INDEX, 1, "开始重建RAG切片");
        try {
            aiTaskExecutor.submit(() -> {
            FarmProcessKey processKey = new FarmProcessKey("reRagChunk", FarmProcessTypeEnum.CONVERT_INDEX);
            try {
                if (key.getKey().equals("KNOW")) {
                    //('KNOW')">知识；val带分类id时按分类重建（含子分类），否则全量重建
                    if (StringUtils.isNotBlank(key.getVal())) {
                        farmReChunkFaceImpl.reChunkByKnowTypes(processKey, key.getVal());
                    } else {
                        farmReChunkFaceImpl.reChunkByKnowAll(processKey);
                    }
                    return;
                }
                if (key.getKey().equals("TYPE")) {
                    //('TYPE')">知识分类
                    farmReChunkFaceImpl.reChunkByKnowTypeAll(processKey);
                    return;
                }
                if (key.getKey().equals("TAG")) {
                    //('TAG')">标签
                    farmReChunkFaceImpl.reChunkByTagAll(processKey);
                    return;
                }
                {
                    FarmProcessUtils.setProcessEnd(processKey, "未找到重构切片的对应方法" + key.getKey());
                }
            } catch (Exception e) {
                FarmProcessUtils.setProcessEnd(processKey, "重构索引失败" + e.getMessage());
            }
            });
        } catch (RejectedExecutionException e) {
            FarmProcessUtils.setProcessEnd(new FarmProcessKey("reRagChunk", FarmProcessTypeEnum.CONVERT_INDEX), "系统繁忙，请稍后重试");
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "系统繁忙，请稍后重试");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 为勾选的切片重新生成向量（选中嵌入）。异步执行，进度走 FarmProcess(key=embedChunk)。
     */
    @PreAuthorize("@farmAction.has('aiflowChunkInfo.edit')")
    @PostMapping("/embedBatch")
    public FarmResponseResult embedBatch(@RequestBody ChunkEmbedDto para) {
        if (para == null || para.getIds() == null || para.getIds().isEmpty()) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
        }
        String llmClientId = para.getLlmClientId();
        List<String> ids = para.getIds();
        FarmProcessUtils.setProcess("embedChunk", FarmProcessTypeEnum.CONVERT_INDEX, 1, "开始嵌入向量，共 " + ids.size() + " 条");
        try {
            aiTaskExecutor.submit(() -> aiflowChunkInfoServiceImpl.embedChunks(ids, llmClientId,
                    new FarmProcessKey("embedChunk", FarmProcessTypeEnum.CONVERT_INDEX)));
        } catch (RejectedExecutionException e) {
            FarmProcessUtils.setProcessEnd(new FarmProcessKey("embedChunk", FarmProcessTypeEnum.CONVERT_INDEX), "系统繁忙，请稍后重试");
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "系统繁忙，请稍后重试");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 为当前列表查询条件命中的全部切片重新生成向量（全部嵌入，跨分页）。
     * <p>查询条件的构造与 {@link #queryAll(DataQueryDto)} 保持一致（APPTITLE 模糊、CTIME 倒序），
     * 服务端按分页拉取全部命中 ID 后再逐条嵌入。异步执行，进度走 FarmProcess(key=embedChunk)。
     */
    @PreAuthorize("@farmAction.has('aiflowChunkInfo.edit')")
    @PostMapping("/embedAll")
    public FarmResponseResult embedAll(@RequestBody ChunkEmbedDto para) {
        DataQueryDto queryDto = (para == null || para.getQuery() == null) ? new DataQueryDto() : para.getQuery();
        DataQuery dataQuery = DataQuery.getInstance(queryDto);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (APPTITLE like ?)", FarmDbLikeModel.ALL);
        String llmClientId = para == null ? null : para.getLlmClientId();
        FarmProcessUtils.setProcess("embedChunk", FarmProcessTypeEnum.CONVERT_INDEX, 1, "开始查询待嵌入切片");
        try {
            aiTaskExecutor.submit(() -> {
                FarmProcessKey processKey = new FarmProcessKey("embedChunk", FarmProcessTypeEnum.CONVERT_INDEX);
                try {
                    List<String> ids = collectAllChunkIds(dataQuery);
                    if (ids.isEmpty()) {
                        FarmProcessUtils.setProcessEnd(processKey, "当前查询条件下没有可嵌入的切片");
                        return;
                    }
                    aiflowChunkInfoServiceImpl.embedChunks(ids, llmClientId, processKey);
                } catch (Exception e) {
                    FarmProcessUtils.setProcessEnd(processKey, "嵌入失败：" + e.getMessage());
                }
            });
        } catch (RejectedExecutionException e) {
            FarmProcessUtils.setProcessEnd(new FarmProcessKey("embedChunk", FarmProcessTypeEnum.CONVERT_INDEX), "系统繁忙，请稍后重试");
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "系统繁忙，请稍后重试");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 按查询条件跨分页收集全部命中切片 ID。列表查询不返回 CHUNKTEXT/EMBEDDING（大字段），
     * 这里仅取 ID，正文与向量在嵌入时通过 findById 逐条加载，避免一次性把大字段全部载入内存。
     */
    private List<String> collectAllChunkIds(DataQuery dataQuery) {
        dataQuery.setPageSize(500);
        List<String> ids = new java.util.ArrayList<>();
        int page = 1;
        while (true) {
            dataQuery.setPage(page);
            DataResult result = aiflowChunkInfoServiceImpl.searchAiflowChunkInfo(dataQuery);
            List<AiflowChunkInfo> rows = result.getData(AiflowChunkInfo.class);
            if (rows == null || rows.isEmpty()) {
                break;
            }
            for (AiflowChunkInfo row : rows) {
                ids.add(row.getId());
            }
            if (page >= result.getTotalPage()) {
                break;
            }
            page++;
        }
        return ids;
    }

    @PreAuthorize("@farmAction.has('aiflowChunkInfo.query')")
    @PostMapping("/delAllChunk")
    public FarmResponseResult delAllChunk(@RequestBody KeyValueDto key) {
        farmChunkFaceImpl.deleteAll(F2EObjectT.valueOf(key.getKey()));
        farmChunkIndexImpl.deleteAllIndex(F2EObjectT.valueOf(key.getKey()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    @PreAuthorize("@farmAction.has('aiflowChunkInfo.query')")
    @PostMapping("/ragSearch")
    public FarmResponseResult ragSearch(@RequestBody SearchDto query) {
        List<SkcChunkIndexDoc> docs = farmChunkIndexImpl.search(RagQuery.getInstance(query.getWord(), query.getClientId(), FarmStringUtils.getSet(query.getModel())));
        DataResult result = new DataResult(SkcChunkIndexDoc.getListMap(docs), docs.size());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result.getData());
    }

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunkInfo.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (APPTITLE like ?)", FarmDbLikeModel.ALL);
        DataResult result = aiflowChunkInfoServiceImpl.searchAiflowChunkInfo(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 添加数据
     *
     * @param aiflowChunkInfoDto
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunkInfo.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody AiflowChunkInfoDto aiflowChunkInfoDto) {
        AiflowChunkInfo aiflowChunkInfo = aiflowChunkInfoServiceImpl.insertAiflowChunkInfoEntity(FarmBeanUtils.copyProperties(aiflowChunkInfoDto, new AiflowChunkInfo()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, aiflowChunkInfo.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param aiflowChunkInfoDto
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunkInfo.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody AiflowChunkInfoDto aiflowChunkInfoDto) {
        aiflowChunkInfoDto.setId(id);
        aiflowChunkInfoServiceImpl.editAiflowChunkInfoEntity(FarmBeanUtils.copyProperties(aiflowChunkInfoDto, new AiflowChunkInfo()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunkInfo.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        //先删索引后删库：索引删除失败则 DB 不动（保持一致）；
        //反过来"DB 已删、索引残留"会产生搜索能命中但详情加载失败的僵尸索引，故顺序不可颠倒
        farmChunkIndexImpl.deleteIndex(List.of(id));
        aiflowChunkInfoServiceImpl.delAiflowChunkInfo(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('aiflowChunkInfo.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        //同 delSubmit：先索引后库，索引删除失败则整批不动
        farmChunkIndexImpl.deleteIndex(ids);
        for (String id : ids) {
            aiflowChunkInfoServiceImpl.delAiflowChunkInfo(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunkInfo.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        AiflowChunkInfo aiflowChunkInfo = aiflowChunkInfoServiceImpl.getAiflowChunkInfoById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(aiflowChunkInfo, new AiflowChunkInfoDto()));
    }
}
