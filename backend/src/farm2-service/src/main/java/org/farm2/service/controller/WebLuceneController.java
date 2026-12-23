package org.farm2.service.controller;

import org.farm2.search.lucene.dto.IndexInfoDto;
import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.dto.KeyValueDto;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.search.api.document.IndexDocument;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.search.api.IndexEngine;
import org.farm2.search.api.SearchEngine;
import org.farm2.search.api.response.IndexInfo;
import org.farm2.search.api.SearchEngineManager;
import org.farm2.search.api.VectorDimensionProvider;
import org.farm2.service.dto.LessIndexDto;
import org.farm2.service.event.utils.KnowIndexDocumentBuilder;
import org.farm2.service.lucene.doc.KnowIndexDocument;
import org.farm2.skc.enums.KnowFileTypeEnum;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 索引管理。写入/重建统一走注入的 {@link SearchEngineManager}，不再直接操作 Lucene 目录。
 *
 * @author cbtg自动生成  2025-1-2 22:01:57
 */
@Slf4j
@RestController
@RequestMapping("/api/lucene")
public class WebLuceneController {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private KnowIndexDocumentBuilder snowIndexDocumentBuilder;
    @Autowired
    private KnowIndexDocumentBuilder knowIndexDocumentBuilder;
    @Autowired
    private SearchEngineManager searchEngineManager;
    @Autowired
    private org.farm2.auth.face.FarmParameter farmParameter;

    /** RAG 向量维度提供者，由 farm2-ai 装配；未装配（如纯 Lucene 无向量模块）时为 null。 */
    @Autowired(required = false)
    private VectorDimensionProvider vectorDimensionProvider;

    /**
     * 当前启用的检索后端（lucene/es）。该属性是唯一真相源，决定哪个 SearchEngineManager 被装配；
     * 直接回传给前端展示，无需改动检索抽象接口。缺省为 lucene。
     */
    @Value("${farm2.search.engine:lucene}")
    private String searchEngine;

    private IndexEngine mainIndex() {
        return searchEngineManager.getIndexEngine(SearchEngineManager.INDEX_MAIN);
    }

    private IndexEngine ragIndex() {
        return searchEngineManager.getIndexEngine(SearchEngineManager.INDEX_RAG);
    }

    @PreAuthorize("@farmAction.has('lucene.del')")
    @PostMapping("/del")
    public FarmResponseResult del(@RequestBody KeyValueDto key) throws IOException {
        // 常驻 IndexWriter 持有目录锁，不能再物理删除目录；改为引擎清空全部文档（deleteAll 内部已 commit）。
        if (key.getKey().equals("text")) {
            mainIndex().deleteAll();
        }
        if (key.getKey().equals("rag")) {
            ragIndex().deleteAll();
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 索引信息读取
     */
    @PreAuthorize("@farmAction.has('lucene.info')")
    @PostMapping("/info")
    public FarmResponseResult info() {
        Map<String, Object> data = new HashMap<>();
        // 当前检索后端标识（lucene/es），供前端展示引擎类型；切换需重启。
        data.put("engine", searchEngine);
        // 引擎元信息（名称/版本/健康）。实现内部已对版本、健康读取做容错。
        data.put("engineInfo", searchEngineManager.engineInfo());
        // ES 后端连接可用性：仅 ES 模式有值；用于前端 banner 展示状态徽章 + "重新连接"按钮。
        data.put("esAvailable", buildEsAvailability());
        // RAG 向量维度；未装配 VectorDimensionProvider 时回退 -1（前端显示「—」）。
        int vectorDims = -1;
        if (vectorDimensionProvider != null) {
            try {
                vectorDims = vectorDimensionProvider.getVectorDimension(SearchEngineManager.INDEX_RAG);
            } catch (RuntimeException e) {
                log.warn("读取 RAG 向量维度失败", e);
            }
        }
        data.put("vectorDims", vectorDims);
        // 主索引 model 取自 IndexModelEnum（KNOW_DOC/FILE）。
        data.put("models", modelDistribution(searchEngineManager.main(), this::mainModelName));
        // RAG 索引 model 取自 F2EObjectT（KNOW/FILE 等），枚举域不同需单独映射。
        data.put("ragModels", modelDistribution(searchEngineManager.rag(), this::ragModelName));
        data.put("text", toInfoDto("文本索引", mainIndex().info()));
        data.put("rag", toInfoDto("RAG索引", ragIndex().info()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * 重新连接 ES：根据最新 farm2.config.es.* 参数重建客户端。
     * Lucene 模式调用会返回 400；ES 模式失败保留旧 client + availability 标红。
     */
    @PreAuthorize("@farmAction.has('lucene.es.reload')")
    @PostMapping("/es/reload")
    public FarmResponseResult esReload() {
        SearchEngineManager.EsBackendStatus av;
        try {
            av = searchEngineManager.esReload(farmParameter::getStringParameter);
        } catch (UnsupportedOperationException e) {
            // Lucene 后端走 SearchEngineManager 默认实现，调用即抛
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "当前引擎为 Lucene，无 ES 客户端");
        }
        Map<String, Object> data = new HashMap<>();
        data.put("status", av.status().name());
        data.put("message", av.message());
        data.put("target", av.target());
        data.put("available", av.isAvailable());
        return FarmResponseResult.getInstance(
                av.isAvailable() ? FarmResponseCode.SUCESS : FarmResponseCode.ERROR,
                data);
    }

    /**
     * 重新加载 Lucene 索引目录：根据最新 farm2.config.lucene.index.dir /
     * farm2.config.lucene.rag.dir 参数重建 {@code LuceneIndexAccess}。
     *
     * <p>与 {@link #esReload()} 对称，区别是面向 Lucene 后端：建新 access 成功 →
     * 原子 swap holder 引用（旧 access 由 manager 负责关闭，in-flight 读写继续走旧
     * access 不被打断）；任一路径加载失败 → 保留旧 holder，返回 UNAVAILABLE。
     * ES 模式调用返回 ERROR。
     */
    @PreAuthorize("@farmAction.has('lucene.reload')")
    @PostMapping("/reload")
    public FarmResponseResult reload() {
        if (!(searchEngineManager instanceof org.farm2.search.lucene.engine.LuceneSearchEngineManager lsm)) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "当前引擎非 Lucene，不支持 reload");
        }
        SearchEngineManager.EsBackendStatus av = lsm.luceneReload(farmParameter::getStringParameter);
        Map<String, Object> data = new HashMap<>();
        data.put("status", av.status().name());
        data.put("message", av.message());
        data.put("target", av.target());
        data.put("available", av.isAvailable());
        return FarmResponseResult.getInstance(
                av.isAvailable() ? FarmResponseCode.SUCESS : FarmResponseCode.ERROR,
                data);
    }

    /**
     * 把 {@link SearchEngineManager.EsBackendStatus} 包装为 Map 供前端展示。
     * 状态 UNSUPPORTED（Lucene 模式）时返回 null，前端据此隐藏 ES 相关 UI。
     */
    private Map<String, Object> buildEsAvailability() {
        SearchEngineManager.EsBackendStatus av = searchEngineManager.esAvailability();
        if (av.status() == SearchEngineManager.EsBackendStatus.Status.UNSUPPORTED) {
            return null;
        }
        Map<String, Object> map = new HashMap<>();
        map.put("status", av.status().name());
        map.put("message", av.message());
        map.put("target", av.target());
        map.put("available", av.isAvailable());
        return map;
    }

    private IndexInfoDto toInfoDto(String title, IndexInfo info) {
        IndexInfoDto dto = new IndexInfoDto();
        dto.setTitle(title);
        dto.setSize(info.docCount());
        dto.setPath(info.description());
        dto.setExists(info.exists());
        dto.setSizeBytes(info.sizeBytes());
        dto.setDeletedDocs(info.deletedDocs());
        dto.setSegmentCount(info.segmentCount());
        return dto;
    }

    /**
     * 文档类型分布：对指定引擎的 model 字段做 terms 统计，映射为中文名并按文档数降序。
     * 任一异常都返回空列表，不影响 info 其它数据。主索引与 RAG 索引的 model 枚举域不同，
     * 由 nameMapper 分别映射。
     *
     * @param engine     主索引用 {@link SearchEngineManager#main()}，RAG 用 {@link SearchEngineManager#rag()}
     * @param nameMapper 枚举 key → 中文显示名
     */
    private List<Map<String, Object>> modelDistribution(SearchEngine engine,
                                                        java.util.function.Function<String, String> nameMapper) {
        try {
            Map<String, Long> counts = engine.termCounts("model");
            List<Map<String, Object>> models = new ArrayList<>();
            counts.forEach((key, count) -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("key", key);
                m.put("name", nameMapper.apply(key));
                m.put("count", count);
                models.add(m);
            });
            models.sort(Comparator.comparingLong((Map<String, Object> m) -> ((Number) m.get("count")).longValue()).reversed());
            return models;
        } catch (RuntimeException e) {
            log.warn("读取文档类型分布失败", e);
            return List.of();
        }
    }

    /** 主索引 model（IndexModelEnum）→ 中文显示名；未知值原样透传。 */
    private String mainModelName(String key) {
        if (key == null) {
            return "未知";
        }
        return switch (key) {
            case "KNOW_DOC" -> "知识文档";
            case "FILE" -> "附件";
            default -> key;
        };
    }

    /**
     * RAG 索引 model（F2EObjectT）→ 中文显示名。
     * 直接复用枚举自带的 title，避免与主索引硬编码映射重复维护；未知值原样透传。
     */
    private String ragModelName(String key) {
        if (key == null) {
            return "未知";
        }
        try {
            return F2EObjectT.valueOf(key).getTitle();
        } catch (IllegalArgumentException e) {
            return key;
        }
    }


    @PreAuthorize("@farmAction.has('lucene.index')")
    @PostMapping("/index")
    public FarmResponseResult index(@RequestBody KeyValueDto key) throws IOException {
        if (key.getKey().equals("text")) {
            FarmProcessUtils.setProcess(key.getKey(), FarmProcessTypeEnum.CONVERT_INDEX, 1, "开始");
            new Thread(() -> reIndexAllKnow(key.getKey())).start();
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 重建部分索引
     */
    @PreAuthorize("@farmAction.has('lucene.index')")
    @PostMapping("/lessindex")
    public FarmResponseResult lessIndex(@RequestBody LessIndexDto key) throws IOException {
        FarmProcessKey processKey = new FarmProcessKey(FarmUUID.getUUID32(), FarmProcessTypeEnum.CONVERT_INDEX);
        if (key.getType().equals("text")) {
            FarmProcessUtils.setProcess(processKey.getKey(), processKey.getType(), 1, "开始");
            new Thread(() -> reIndexAllKnow(key.getIds(), processKey)).start();
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, processKey);
    }





    /**
     * 重新创建指定知识的索引
     */
    private void reIndexAllKnow(List<String> knowIds, FarmProcessKey key) {
        int no = 0;
        List<IndexDocument> docs = new ArrayList<>();
        for (String knowId : knowIds) {
            no++;
            FarmProcessUtils.setProcess(key.getKey(), key.getType(), no * 100 / knowIds.size(), no + "/" + knowIds.size());
            addKnowIndexDoc(docs, knowId);
        }
        List<String> ids = docs.stream().map(IndexDocument::id).toList();
        mainIndex().deleteIndex(ids);
        mainIndex().createIndex(docs);
        FarmProcessUtils.setProcessEnd(key.getKey(), key.getType(), "完成" + no + "条索引");
    }


    /**
     * 重建项目中所有任务索引
     */



    /**
     * 重新创建所有知识的索引
     */
    private void reIndexAllKnow(String key) {
        // 全量重建：进入批量装载模式提速（ES refresh=false + 临时关 refresh_interval），finally 恢复。
        mainIndex().beginBulkLoad();
        try {
            DataQuery query = new DataQuery();
            query.setPageSize(100);
            query.setDistinct(true, "A.ID");
            int page = 1;
            final Integer[] knowNum = {0};
            while (true) {
                List<IndexDocument> docs = new ArrayList<>();
                query.setPage(page);
                page++;
                DataResult result = skcKnowServiceImpl.searchSkcKnow(query);
                if (result.getData().size() <= 0) {
                    break;
                } else {
                    final Integer[] n = {0};
                    result.runDataHandle(new ResultDataHandle() {
                        @Override
                        public void handle(Map<String, Object> row) {
                            try {
                                FarmProcessUtils.setProcess(key, FarmProcessTypeEnum.CONVERT_INDEX,
                                        result.getPage() * 100 / result.getTotalPage() - 1,
                                        result.getPage() + "/" + result.getTotalPage() + "(当前处理:" + (++n[0]) + "/" + result.getData().size() + ")");
                                String knowId = (String) row.get("ID");
                                knowNum[0]++;
                                addKnowIndexDoc(docs, knowId);
                            } catch (Exception e) {
                                log.error("知识索引重建条目处理失败", e);
                            }
                        }
                    });
                }
                List<String> docIds = docs.stream().map(IndexDocument::id).toList();
                mainIndex().deleteIndex(docIds);
                mainIndex().createIndex(docs);
            }
            FarmProcessUtils.setProcessEnd(key, FarmProcessTypeEnum.CONVERT_INDEX, "完成" + knowNum[0] + "条知识索引");
        } finally {
            mainIndex().endBulkLoad();
        }
    }

    /**
     * 添加一个知识的索引到队列中（知识正文 + 其附件）
     */
    private void addKnowIndexDoc(List<IndexDocument> docs, String knowid) {
        KnowIndexDocument doc = snowIndexDocumentBuilder.getKnowDoc(knowid);
        if (doc != null) {
            docs.add(doc.build());
            List<String> files = skcKnowServiceImpl.getKnowFiles(knowid, KnowFileTypeEnum.KNOW_FILE.getKey());
            for (String fileid : files) {
                try {
                    KnowIndexDocument filedoc = snowIndexDocumentBuilder.getFileDoc(knowid, fileid);
                    if (filedoc != null) {
                        docs.add(filedoc.build());
                    }
                } catch (IOException e) {
                    log.error("读取知识附件索引文档失败", e);
                }
            }
        }
    }

}
