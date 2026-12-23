package org.farm2.aiflow.service.impl;

import com.farm2.llm.client.inter.Farm2EmbedClientInter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.flow.utils.FlowEmbeddingUtils;
import org.farm2.aiflow.app.model.SkcChunkIndexDoc;
import org.farm2.aiflow.app.search.model.RagQuery;
import org.farm2.aiflow.dao.AiflowChunkInfoDao;
import org.farm2.aiflow.domain.AiflowChunkInfo;
import org.farm2.aiflow.service.FarmChunkIndexInter;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.search.api.DocFilter;
import org.farm2.search.api.DocFilters;
import org.farm2.search.api.request.HybridSearchRequest;
import org.farm2.search.api.document.IndexDocument;
import org.farm2.search.api.IndexEngine;
import org.farm2.search.api.request.PageRequest;
import org.farm2.search.api.request.RrfOptions;
import org.farm2.search.api.SearchEngineManager;
import org.farm2.search.api.request.SearchRequest;
import org.farm2.search.api.response.SearchResponse;
import org.farm2.search.api.query.MultiMatchClause;
import org.farm2.search.api.query.QueryClause;
import org.farm2.search.api.query.TermsClause;
import org.farm2.search.api.query.VectorClause;
import org.farm2.search.lucene.doc.enums.DocumentTitleEnum;
import org.farm2.aiflow.app.face.ChunkKnowFace;
import org.farm2.aiflow.app.face.FaceTag;
import org.farm2.aiflow.app.face.FaceType;
import org.farm2.tools.base.FarmCollectionUtils;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.WhereInRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
public class FarmChunkIndexImpl implements FarmChunkIndexInter {
    @Autowired
    private AiflowChunkInfoDao aiflowChunkInfoDao;
    private static final String NONE_FILEKEY = "NONE";
    /**
     * 知识域素材源（依赖倒置：farm2-know 实现并注入，本模块不直接依赖知识模块）
     */
    @Autowired
    private ChunkKnowFace chunkKnowFace;
    @Autowired
    private LlmClientServiceInter llmClientServiceImpl;
    @Autowired
    private SearchEngineManager searchEngineManager;

    private IndexEngine ragIndex() {
        return searchEngineManager.getIndexEngine(SearchEngineManager.INDEX_RAG);
    }

    @Override
    public void addIndex(String appId, String fileId) {
        List<AiflowChunkInfo> chunks = aiflowChunkInfoDao.find(DBRuleList.getInstance()
                .add(new DBRule("APPID", appId, "="))
                .add(new DBRule("FILEID", StringUtils.isNotBlank(fileId) ? fileId : NONE_FILEKEY, "="))
                .toList());
        deleteIndex(chunks.stream().map(AiflowChunkInfo::getId).collect(Collectors.toList()));
        addIndexByIds(chunks.stream().map(AiflowChunkInfo::getId).collect(Collectors.toList()));
    }

    /**
     * 按切片 ID 列表写入（覆盖）RAG 索引。创建索引时会实时查询知识分类标签和问答标签。
     */
    @Override
    public void addIndexByIds(List<String> ids) {
        List<AiflowChunkInfo> chunks = aiflowChunkInfoDao.find(DBRuleList.getInstance()
                .add(new WhereInRule("ID", new HashSet<>(ids)))
                .toList());
        //查询对应的切片记录
        List<IndexDocument> docs = new ArrayList<>();
        // 批次内按 appid 记忆化标签/分类查询：同一知识（分类/标签）通常有多个切片，
        // 不缓存的话每个切片都重复查一次同样的标签和分类（N+1）
        Map<String, List<FaceTag>> knowTagsCache = new HashMap<>();
        Map<String, List<FaceType>> knowTypesCache = new HashMap<>();
        Map<String, List<FaceTag>> typeTagsCache = new HashMap<>();
        Map<String, Set<String>> tagTypeidsCache = new HashMap<>();
        for (AiflowChunkInfo info : chunks) {
            IndexDocument.Builder doc = IndexDocument.builder(info.getId());
            // id 必须同时作为字段写入：检索命中侧 SkcChunkIndexDoc.id 从 fields 读取，
            // 缺失会导致 INJECT/RERANK 等组件拿到 null id（候选列表显示"- null:"、按 id 匹配全部失配）；
            // Lucene 的 updateDocument(Term("id",id)) / deleteByField("id") 也依赖该字段存在
            doc.keyword(DocumentTitleEnum.id.name(), info.getId());
            //构造索引文档
            doc.keyword(DocumentTitleEnum.appId.name(), info.getAppid());
            doc.keyword(DocumentTitleEnum.fileId.name(), info.getFileid());
            //EMBSIZE 可能为 null（历史数据），用 Integer 比较避免自动拆箱 NPE
            if (info.getEmbsize() != null && info.getEmbsize() > 0) {
                doc.vector(DocumentTitleEnum.embedding_vector.name(),
                        FlowEmbeddingUtils.convertByteArrayToFloatArray(info.getEmbedding()));
            }
            doc.text(DocumentTitleEnum.text.name(), info.getChunktext());
            doc.keyword(DocumentTitleEnum.etime.name(), info.getCtime());
            doc.text(DocumentTitleEnum.title.name(), info.getApptitle());
            doc.keyword(DocumentTitleEnum.model.name(), info.getAppmodel());
            if (info.getAppmodel().equals(F2EObjectT.KNOW.name())) {
                List<FaceTag> tags = knowTagsCache.computeIfAbsent(info.getAppid(), chunkKnowFace::getKnowTags);
                List<FaceType> types = knowTypesCache.computeIfAbsent(info.getAppid(), appid -> chunkKnowFace.getKnowTypes(appid, true));
                doc.keyword(DocumentTitleEnum.typeIds.name(), cleanList(types.stream()
                        .filter(Objects::nonNull)
                        .map(FaceType::getAllPath)
                        .filter(Objects::nonNull)
                        .flatMap(List::stream)
                        .map(FaceType::getId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .collect(Collectors.toList())));
                doc.text(DocumentTitleEnum.typeTitles.name(), types.stream().map(type -> type.getAllPath().stream().map(FaceType::getName).collect(Collectors.joining(","))).collect(Collectors.joining(",")));
                doc.keyword(DocumentTitleEnum.tagKeys.name(), lowerList(tags.stream().map(FaceTag::getTagkey).collect(Collectors.toList())));
                doc.text(DocumentTitleEnum.tagTitles.name(), tags.stream().map(FaceTag::getName).collect(Collectors.joining(",")));
            }
            if (info.getAppmodel().equals(F2EObjectT.TYPE.name())) {
                List<FaceTag> tags = typeTagsCache.computeIfAbsent(info.getAppid(), chunkKnowFace::getTypeTags);
                doc.keyword(DocumentTitleEnum.typeIds.name(), List.of(info.getAppid()));
                doc.text(DocumentTitleEnum.typeTitles.name(), info.getApptitle());
                doc.keyword(DocumentTitleEnum.tagKeys.name(), lowerList(tags.stream().map(FaceTag::getTagkey).collect(Collectors.toList())));
                doc.text(DocumentTitleEnum.tagTitles.name(), tags.stream().map(FaceTag::getName).collect(Collectors.joining(",")));
            }
            if (info.getAppmodel().equals(F2EObjectT.TAG.name())) {
                Set<String> typeIds = tagTypeidsCache.computeIfAbsent(info.getAppid(), chunkKnowFace::getTagTypeids);
                doc.keyword(DocumentTitleEnum.typeIds.name(), cleanList(new ArrayList<>(typeIds)));
                doc.text(DocumentTitleEnum.typeTitles.name(), "节省性能暂不加载");
                doc.keyword(DocumentTitleEnum.tagKeys.name(), List.of(info.getAppid().toLowerCase()));
                doc.text(DocumentTitleEnum.tagTitles.name(), info.getApptitle());
            }
            docs.add(doc.build());
        }
        ragIndex().deleteIndex(ids);
        ragIndex().createIndex(docs);
    }

    /**
     * 清洗字符串列表：去空白/去空、保序去重。用于多值 KEYWORD 字段（typeIds）。
     */
    private List<String> cleanList(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .collect(Collectors.toList());
    }

    /**
     * 清洗并统一转小写，用于 tagKeys（查询端也会 toLowerCase，大小写口径必须一致）。
     */
    private List<String> lowerList(List<String> values) {
        return cleanList(values).stream().map(String::toLowerCase).collect(Collectors.toList());
    }

    @Override
    public void deleteIndex(List<String> ids) {
        ragIndex().deleteIndex(ids);
    }


    @Override
    public void deleteAppIndex(String appId) {
        List<AiflowChunkInfo> chunks = aiflowChunkInfoDao.find(DBRuleList.getInstance()
                .add(new DBRule("APPID", appId, "="))
                .toList());
        deleteIndex(chunks.stream().map(AiflowChunkInfo::getId).collect(Collectors.toList()));
    }

    @Override
    public void deleteAppIndex(String appId, String fileId) {
        List<AiflowChunkInfo> chunks = aiflowChunkInfoDao.find(DBRuleList.getInstance()
                .add(new DBRule("APPID", appId, "="))
                .add(new DBRule("FILEID", fileId, "="))
                .toList());
        deleteIndex(chunks.stream().map(AiflowChunkInfo::getId).collect(Collectors.toList()));
    }

    @Override
    public void deleteFileIndex(List<String> fileids) {
        List<AiflowChunkInfo> chunks = aiflowChunkInfoDao.find(DBRuleList.getInstance()
                .add(new WhereInRule("FILEID", new HashSet<>(fileids)))
                .toList());
        deleteIndex(chunks.stream().map(AiflowChunkInfo::getId).collect(Collectors.toList()));
    }

    @Override
    public void deleteAppAndFileIndex(String appId) {
        List<AiflowChunkInfo> chunks = aiflowChunkInfoDao.find(DBRuleList.getInstance()
                .add(new DBRule("APPID", appId, "="))
                .toList());
        deleteIndex(chunks.stream().map(AiflowChunkInfo::getId).collect(Collectors.toList()));
    }

    @Override
    public void reIndexAll(FarmProcessKey reRagIndex) {
        FarmProcessUtils.setProcess(reRagIndex, 1, "开始重建RAG索引");
        // 全量重建批大小：默认 DataQuery pageSize=10，对 ES 而言每批 wait_for refresh 约 1s，
        // 3337 条切片要跑数百批，累计等待数百秒。放大到 200 批 + 批量装载模式（refresh=false）
        // 可大幅提速。Lucene 端 begin/endBulkLoad 是空实现，不受影响。
        final int bulkPageSize = 200;
        DataQuery query = DataQuery.getInstance().setPageSize(bulkPageSize);
        query.addSort(new DBSort("ID", DBSort.SORT_TYPE.ASC));
        DataResult result = aiflowChunkInfoDao.queryData(query);
        IndexEngine rag = ragIndex();
        // 进入批量装载模式：ES 临时关 refresh_interval、副本置 0、bulk refresh=false；
        // 结束时在 finally 里恢复设置 + refresh + forcemerge，保证即使中途异常也能回到正常状态。
        rag.beginBulkLoad();
        int error = 0;
        try {
            for (int n = 1; n <= result.getTotalPage(); n++) {
                query.setPage(n);
                List<AiflowChunkInfo> chunks = aiflowChunkInfoDao.queryData(query).getData(AiflowChunkInfo.class);
                FarmProcessUtils.setProcess(reRagIndex, n * 100 / result.getTotalPage(),
                        "重建RAG索引: " + n + "/" + result.getTotalPage() + "，失败" + error);
                try {
                    addIndexByIds(chunks.stream().map(AiflowChunkInfo::getId).collect(Collectors.toList()));
                } catch (Exception e) {
                    // 单批失败不中断整体重建，累计错误数并继续（与原有 error 计数语义一致）。
                    error++;
                    log.error("RAG 索引重建第 {} 批失败", n, e);
                }
            }
        } finally {
            rag.endBulkLoad();
        }
        FarmProcessUtils.setProcessEnd(reRagIndex, "RAG索引重建完成，共" + result.getTotalSize() + "条，失败" + error);
    }

    @Override
    public List<SkcChunkIndexDoc> search(RagQuery ragQuery) {
        if (StringUtils.isBlank(ragQuery.getWord())) {
            //如果没向量检索词，就取消向量检索
            ragQuery.setEmbeddingClientId(null);//就取消向量检索
            if (StringUtils.isBlank(ragQuery.getSearchKey())) {
                //还没有全文检索词，就直接返回空结果
                return List.of();
            }
        } else {
            if (StringUtils.isBlank(ragQuery.getSearchKey())) {
                //如果有向量检索词，但是没有全文检索词，就使用向量检索词作为全文检索词
                ragQuery.setWord(ragQuery.getWord());
            }
        }
        Set<String> myKnowIds = chunkKnowFace.getUserReadKnowIds(FarmUserContextLoader.getCurrentUserKey());
        Set<String> myTypeids = chunkKnowFace.getUserReadTypeids(FarmUserContextLoader.getCurrentUserKey());
        String currentUserkey = FarmUserContextLoader.isLogin() ? FarmUserContextLoader.getCurrentUserKey() : "NONE";

        List<String> textFields = Arrays.asList(
                DocumentTitleEnum.text.name(),
                DocumentTitleEnum.tagTitles.name(),
                DocumentTitleEnum.title.name(),
                DocumentTitleEnum.typeTitles.name());
        Map<String, Float> boosts = Map.of(
                DocumentTitleEnum.title.name(), 2.0f,
                DocumentTitleEnum.tagTitles.name(), 2.0f);
        //后置权限兜底（第三层）：能下推的模型/分类/标签/切片条件已作为 FILTER 子句下推，
        //这里仅保留需要逐行判断的复杂 ACL（与旧 Farm2LuceneFilterInter 语义一致）。
        //withFields 声明 indexSearchPopHandle 判定读取的字段：引擎候选过滤阶段只加载这些字段，
        //避免全字段加载正文大字段。改动 indexSearchPopHandle 的取字段逻辑时必须同步维护该清单。
        DocFilter postFilter = DocFilters.withFields(doc -> indexSearchPopHandle(doc, currentUserkey,
                        myKnowIds, myTypeids),
                Set.of(DocumentTitleEnum.typeIds.name(),
                        DocumentTitleEnum.model.name(),
                        DocumentTitleEnum.userKey.name(),
                        DocumentTitleEnum.appId.name()));

        if (StringUtils.isNotBlank(ragQuery.getEmbeddingClientId())) {
            /*
             * 混合检索：文本路 + 向量路，RRF 融合
             */
            Farm2EmbedClientInter embedClient = llmClientServiceImpl.getEmbeddingClient(ragQuery.getEmbeddingClientId());
            float[] vector;
            try {
                vector = embedClient.getEmbedding(ragQuery.getWord());
            } catch (Exception e) {
                throw new RuntimeException("无法获取有效的模型向量" + e.getMessage());
            }
            VectorClause vectorClause = new VectorClause(
                    DocumentTitleEnum.embedding_vector.name(), vector, 100);
            QueryClause textClause = null;
            if (StringUtils.isNotBlank(ragQuery.getSearchKey())) {
                textClause = new MultiMatchClause(textFields, ragQuery.getSearchKey(), boosts);
            }
            HybridSearchRequest.Builder builder = HybridSearchRequest
                    .builder(SearchEngineManager.INDEX_RAG)
                    .vector(vectorClause)
                    .text(textClause)
                    //旧 RAG 检索固定返回约 200 条供上层二次筛选；这里用候选窗口 500、页大小 200 保持口径。
                    .page(new PageRequest(1, 200, 500))
                    .postFilter(postFilter)
                    // 调高向量权重（precision 更高，源自白盒评测结论）
                    .rrf(new RrfOptions(RrfOptions.DEFAULT_K, 500, 1.5f));
            addFilters(builder, ragQuery);
            SearchResponse response = searchEngineManager.rag().hybridSearch(builder.build());
            return response.hits().stream()
                    .map(hit -> new SkcChunkIndexDoc(hit.fields()))
                    .collect(Collectors.toList());
        } else {
            /*
             * 纯文本全文检索
             */
            SearchRequest.Builder builder = SearchRequest
                    .builder(SearchEngineManager.INDEX_RAG)
                    .clause(new MultiMatchClause(textFields, ragQuery.getSearchKey(), boosts))
                    .page(new PageRequest(1, 200, 500))
                    .postFilter(postFilter);
            addFilters(builder, ragQuery);
            SearchResponse response = searchEngineManager.rag().search(builder.build());
            return response.hits().stream()
                    .map(hit -> new SkcChunkIndexDoc(hit.fields()))
                    .collect(Collectors.toList());
        }
    }

    /**
     * 把可结构化下推的过滤条件（模型/分类/标签/切片）翻译为 FILTER 子句。
     */
    private void addFilters(HybridSearchRequest.Builder builder, RagQuery ragQuery) {
        if (ragQuery.getDocModels() != null && !ragQuery.getDocModels().isEmpty()) {
            builder.filter(new TermsClause(DocumentTitleEnum.model.name(),
                    cleanList(new ArrayList<>(ragQuery.getDocModels()))));
        }
        if (ragQuery.getTypeids() != null && !ragQuery.getTypeids().isEmpty()) {
            builder.filter(new TermsClause(DocumentTitleEnum.typeIds.name(),
                    cleanList(new ArrayList<>(ragQuery.getTypeids()))));
        }
        if (ragQuery.getTagkeys() != null && !ragQuery.getTagkeys().isEmpty()) {
            builder.filter(new TermsClause(DocumentTitleEnum.tagKeys.name(),
                    lowerList(new ArrayList<>(ragQuery.getTagkeys()))));
        }
        if (ragQuery.getAppids() != null && !ragQuery.getAppids().isEmpty()) {
            builder.filter(new TermsClause(DocumentTitleEnum.appId.name(),
                    cleanList(new ArrayList<>(ragQuery.getAppids()))));
        }
    }

    /**
     * 把可结构化下推的过滤条件（模型/分类/标签/切片）翻译为查询子句。
     */
    private void addFilters(SearchRequest.Builder builder, RagQuery ragQuery) {
        if (ragQuery.getDocModels() != null && !ragQuery.getDocModels().isEmpty()) {
            builder.clause(new TermsClause(DocumentTitleEnum.model.name(),
                    cleanList(new ArrayList<>(ragQuery.getDocModels()))));
        }
        if (ragQuery.getTypeids() != null && !ragQuery.getTypeids().isEmpty()) {
            builder.clause(new TermsClause(DocumentTitleEnum.typeIds.name(),
                    cleanList(new ArrayList<>(ragQuery.getTypeids()))));
        }
        if (ragQuery.getTagkeys() != null && !ragQuery.getTagkeys().isEmpty()) {
            builder.clause(new TermsClause(DocumentTitleEnum.tagKeys.name(),
                    lowerList(new ArrayList<>(ragQuery.getTagkeys()))));
        }
        if (ragQuery.getAppids() != null && !ragQuery.getAppids().isEmpty()) {
            builder.clause(new TermsClause(DocumentTitleEnum.appId.name(),
                    cleanList(new ArrayList<>(ragQuery.getAppids()))));
        }
    }

    @Override
    public void deleteAllIndex(F2EObjectT f2EObjectT) {
        ragIndex().deleteIndex(List.of(f2EObjectT.name()), DocumentTitleEnum.model.name());
    }

    /**
     * appIds 单次可提交的硬上限；控制器层通常也会先做一次截断，这里作为最终防线。
     */
    private static final int MAX_APPIDS_PER_QUERY = 10;

    /**
     * 单次查询 partno 排序下的行数硬上限；防止极端情况下（如附件切片数万级）把内存打爆。
     * 由于分页在数据库层已生效，这里主要用于兜底 count 阶段。
     */
    private static final int MAX_ROWS_PER_QUERY = 1000;

    @Override
    public ListByAppResult listByAppIds(List<String> appIds, String model, String fileId, int offset, int limit) {
        // 1. 入参基础校验：appIds/model 空直接返空，避免 SQL 里 IN () 与全表扫
        if (appIds == null || appIds.isEmpty() || StringUtils.isBlank(model)) {
            return new ListByAppResult(List.of(), 0, false);
        }
        // 去空、去重、截断到硬上限
        LinkedHashSet<String> dedupedAppIds = appIds.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (dedupedAppIds.isEmpty()) {
            return new ListByAppResult(List.of(), 0, false);
        }
        if (dedupedAppIds.size() > MAX_APPIDS_PER_QUERY) {
            // 保序截断，前 N 个
            dedupedAppIds = dedupedAppIds.stream()
                    .limit(MAX_APPIDS_PER_QUERY)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
        if (offset < 0) {
            offset = 0;
        }
        if (limit <= 0) {
            limit = 50;
        }

        // 2. 按当前接口用户加载权限集，与 indexSearchPopHandle 的口径完全一致，避免"检索能读、顺序读读不到"的语义漂移
        Set<String> myKnowIds = chunkKnowFace.getUserReadKnowIds(FarmUserContextLoader.getCurrentUserKey());
        Set<String> myTypeids = chunkKnowFace.getUserReadTypeids(FarmUserContextLoader.getCurrentUserKey());
        String currentUserkey = FarmUserContextLoader.isLogin() ? FarmUserContextLoader.getCurrentUserKey() : "NONE";

        // 3. 权限维度按 model 收窄可读 appId 集合。KNOW / TYPE 有明确的 appId 白名单；
        //    TAG 的权限维度不是 appId 直接映射（要看 typeIds 交集），
        //    走"先按 appid IN 查出记录，再按 typeIds 内存过滤"的兜底路径。
        Set<String> narrowedAppIds = narrowByModel(dedupedAppIds, model, myKnowIds, myTypeids);
        if (narrowedAppIds != null && narrowedAppIds.isEmpty()) {
            // 明确权限维度但一个 appid 都不可读，直接返空，不发 SQL
            return new ListByAppResult(List.of(), 0, false);
        }

        Set<String> effectiveAppIds = narrowedAppIds != null ? narrowedAppIds : dedupedAppIds;

        // 4. DB 侧过滤：APPMODEL + APPID IN (...) + FILEID(可选)；排序按 APPID/FILEID/PARTNO；分页
        DataQuery query = DataQuery.getInstance();
        query.addRule(new DBRule("APPMODEL", model, "="));
        query.addRule(new WhereInRule("APPID", new HashSet<>(effectiveAppIds)));
        if (StringUtils.isNotBlank(fileId)) {
            query.addRule(new DBRule("FILEID", fileId, "="));
        }
        // 稳定排序：同一 appId 聚在一起，附件切片按 fileId 分组、段落按 partno 顺序
        query.addSort(new DBSort("APPID", DBSort.SORT_TYPE.ASC));
        query.addSort(new DBSort("FILEID", DBSort.SORT_TYPE.ASC));
        query.addSort(new DBSort("PARTNO", DBSort.SORT_TYPE.ASC));
        // 5. 权限不映射为 appId 白名单的 model（TAG）——需要一次性拉够候选，
        //    在内存里按 typeIds 过滤后再切页。
        //    权限已映射为 appId 白名单的 model（KNOW/TYPE）——DB 直接分页。
        boolean needsInMemoryPermFilter = needsInMemoryFilter(model);
        int total;
        List<AiflowChunkInfo> pageRows;
        if (needsInMemoryPermFilter) {
            // 拉不超过 MAX_ROWS_PER_QUERY 行到内存做二次过滤，再切页；
            // MCP 场景默认 model=KNOW，走 DB 分页路径，这里只是保留能力上限
            query.setPage(1);
            query.setPageSize(MAX_ROWS_PER_QUERY);
            DataResult raw = aiflowChunkInfoDao.queryData(query.setCount(false));
            List<AiflowChunkInfo> all = raw.getData(AiflowChunkInfo.class);
            List<AiflowChunkInfo> permitted = new ArrayList<>();
            for (AiflowChunkInfo info : all) {
                if (permitByModel(info, model, currentUserkey, myKnowIds, myTypeids)) {
                    permitted.add(info);
                }
            }
            total = permitted.size();
            int endIdx = Math.min(offset + limit, permitted.size());
            pageRows = offset >= permitted.size() ? List.of() : permitted.subList(offset, endIdx);
        } else {
            // DB 层分页
            query.setPage(offset / limit + 1);
            query.setPageSize(limit);
            // 注意：farm2 分页按 page 计算，不接受任意 offset。为了让调用方能自由指定 offset，
            //      我们要求 offset 必须是 limit 的整数倍（控制器层会做归一化）；此处再兜底一次。
            int normalizedOffset = (offset / limit) * limit;
            DataResult result = aiflowChunkInfoDao.queryData(query.setCount(true));
            total = result.getTotalSize();
            List<AiflowChunkInfo> rows = result.getData(AiflowChunkInfo.class);
            if (normalizedOffset != offset) {
                // 调用方传的 offset 不是 limit 的倍数，理论上被控制器归一化了；此处安全兜底切一下
                int skip = offset - normalizedOffset;
                pageRows = skip >= rows.size() ? List.of() : rows.subList(skip, rows.size());
            } else {
                pageRows = rows;
            }
        }

        // 6. 每行组装 SkcChunkIndexDoc：仅填对外需要的字段（不做重新去查 tag/type，避免 N 次 IO 放大）
        List<SkcChunkIndexDoc> docs = new ArrayList<>(pageRows.size());
        for (AiflowChunkInfo info : pageRows) {
            SkcChunkIndexDoc doc = new SkcChunkIndexDoc();
            doc.setId(info.getId());
            doc.setAppId(info.getAppid());
            doc.setFileId(info.getFileid());
            doc.setModel(info.getAppmodel());
            doc.setTitle(info.getApptitle());
            doc.setText(info.getChunktext());
            doc.setEtime(info.getCtime());
            docs.add(doc);
        }

        boolean hasMore = offset + docs.size() < total;
        return new ListByAppResult(docs, total, hasMore);
    }

    /**
     * 按 model 把请求的 appIds 收窄为"接口用户可读的 appIds"。
     * <p>返回 null 表示"该 model 无法通过 appId 白名单直接判定"（如 TAG），
     * 由后续内存过滤兜底；返回空集表示"该 model 有 appId 白名单但一个都不命中"。
     */
    private Set<String> narrowByModel(Set<String> appIds, String model,
                                      Set<String> myKnowIds, Set<String> myTypeids) {
        if (F2EObjectT.KNOW.name().equals(model)) {
            // 知识：myKnowIds 直接是 appId 白名单
            return appIds.stream().filter(myKnowIds::contains).collect(Collectors.toSet());
        }
        if (F2EObjectT.TYPE.name().equals(model)) {
            // 分类：myTypeids 直接是 appId 白名单
            return appIds.stream().filter(myTypeids::contains).collect(Collectors.toSet());
        }
        // TAG：权限维度需要 typeIds 交集，无法在 appId 层白名单收窄
        return null;
    }

    /**
     * {@link #narrowByModel} 返回 null 的 model 走这里逐行判断。
     * 逻辑与 {@link #indexSearchPopHandle} 保持一致的语义（Lucene Document -> AiflowChunkInfo 换血）。
     */
    private boolean permitByModel(AiflowChunkInfo info, String model, String currentUserkey,
                                  Set<String> myKnowIds, Set<String> myTypeids) {
        // AiflowChunkInfo 表本身没有 typeIds/tagKeys 冗余字段，需要按 appid 现查
        // TAG 走 typeIds 交集判定
        if (F2EObjectT.TAG.name().equals(model)) {
            Set<String> typeIds = chunkKnowFace.getTagTypeids(info.getAppid());
            if (typeIds == null || typeIds.isEmpty()) {
                // 与索引侧一致：未挂类别的公共标签，视为可见
                return true;
            }
            return !FarmCollectionUtils.getIntersection(myTypeids, typeIds).isEmpty();
        }
        // 其它 model 已被 narrowByModel 兜底，理论上不会走到这里
        return false;
    }

    /**
     * 该 model 的权限判定是否必须落到"每行 chunk 单独判断"？
     * <p>true：拉候选到内存里逐行过滤（{@link #permitByModel}）；
     * false：DB 层按 appid 白名单一次性收窄（{@link #narrowByModel}）。
     */
    private boolean needsInMemoryFilter(String model) {
        return F2EObjectT.TAG.name().equals(model);
    }


    @Override
    public void addIndex(String appId) {
        addIndex(appId, null);
    }

    /**
     * 索引搜索权限处理（后置 DocFilter）。
     * <p>
     * 入参从旧的 Lucene {@code Document} 改为引擎无关的 {@code Map<String,Object>}：
     * typeIds 是多值 KEYWORD，命中文档里可能是 {@code String}（单值）或 {@code List<String>}（多值），
     * 这里统一用 {@link #toStringList(Object)} 归一化，避免与"逗号拼接串"时代的 split 逻辑混淆。
     */
    private boolean indexSearchPopHandle(Map<String, Object> doc, String currentUserkey,
                                         Set<String> myKnowIds, Set<String> myTypeids) {
        List<String> typeIds = toStringList(doc.get(DocumentTitleEnum.typeIds.name()));
        String model = (String) doc.get(DocumentTitleEnum.model.name());
        boolean noType = typeIds.isEmpty();
        if (noType && !F2EObjectT.TAG.name().equals(model)) {
            String userKey = (String) doc.get(DocumentTitleEnum.userKey.name());
            return userKey != null && userKey.equals(currentUserkey);
        } else {
            if (model.equals(F2EObjectT.KNOW.name())) {
                //知识权限：appId（即 knowId）在可读集合内
                return myKnowIds.contains(doc.get(DocumentTitleEnum.appId.name()));
            }
            if (model.equals(F2EObjectT.TYPE.name())) {
                //分类权限
                return myTypeids.contains(doc.get(DocumentTitleEnum.appId.name()));
            }
            if (model.equals(F2EObjectT.TAG.name())) {
                if (noType) {
                    //未挂类别的公共标签，视为可见（与旧实现一致）
                    return true;
                }
                return !FarmCollectionUtils.getIntersection(myTypeids, typeIds).isEmpty();
            }
            return false;
        }
    }

    /**
     * 把引擎返回的字段值归一化为字符串列表：String 包单元素、List 逐个转字符串、null/空返回空列表。
     */
    @SuppressWarnings("unchecked")
    private List<String> toStringList(Object value) {
        if (value == null) {
            return List.of();
        }
        if (value instanceof List<?>) {
            return ((List<?>) value).stream()
                    .filter(Objects::nonNull)
                    .map(String::valueOf)
                    .filter(s -> !s.isBlank())
                    .collect(Collectors.toList());
        }
        String s = value.toString();
        if (s.isBlank()) {
            return List.of();
        }
        return List.of(s);
    }
}