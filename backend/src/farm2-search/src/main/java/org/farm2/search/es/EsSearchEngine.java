package org.farm2.search.es;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.SortOptions;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import co.elastic.clients.elasticsearch.core.search.TotalHits;
import co.elastic.clients.elasticsearch.core.search.TotalHitsRelation;
import org.farm2.search.api.SearchEngine;
import org.farm2.search.api.request.HighlightOptions;
import org.farm2.search.api.request.PageRequest;
import org.farm2.search.api.request.SearchRequest;
import org.farm2.search.api.response.ResultTag;
import org.farm2.search.api.response.SearchHit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基于 Elasticsearch 的 {@link SearchEngine} 实现。
 *
 * <p>行为对齐 {@code org.farm2.search.lucene.engine.LuceneSearchEngine}：
 * <ul>
 *   <li>顶层 clauses 为空 → match_all；单个直接翻译；多个用 bool.must（AND 语义）。</li>
 *   <li>候选窗口：一次取 {@code size=max(candidateWindow, offset+pageSize)} 条（from=0），
 *       在 Java 侧执行 {@link org.farm2.search.api.DocFilter} 后置权限过滤、标签聚合，再内存分页。
 *       这样后置过滤与标签聚合的口径与 Lucene 完全一致（标签按整个候选集计数，而非当前页）。</li>
 *   <li>totalSize：无后置过滤用 ES totalHits；有后置过滤统计通过过滤的候选数，候选窗口被填满时标 GTE。</li>
 *   <li>高亮：ES unified highlighter，{@code number_of_fragments=0}（返回整字段并在命中处插标签，
 *       对齐 Lucene 返回全文的行为）；无命中片段回退原文并按 fragmentSize 截断。</li>
 * </ul>
 *
 * <p><b>客户端来源</b>：构造时仅持有 {@link EsClientHolder} 引用，每次调用从
 * {@code holder.getClient()} 取当前 {@link ElasticsearchClient}。holder 支持后台热更新
 * （运维改完 ES 配置 + 点"重新连接"后无需重启）。client 为 null 时抛
 * {@link EsUnavailableException}（→ 500）。
 *
 * <p>本类可被子类 {@link EsHybridSearchEngine} 复用查询构造能力。
 */
public class EsSearchEngine implements SearchEngine {

    private static final Logger log = LoggerFactory.getLogger(EsSearchEngine.class);

    protected final EsClientHolder holder;
    protected final String indexName;

    public EsSearchEngine(EsClientHolder holder, String indexName) {
        this.holder = holder;
        this.indexName = indexName;
    }

    /** 子类与本类共用取 client 入口：null 时转 {@link EsUnavailableException}。 */
    protected ElasticsearchClient clientOrThrow() {
        ElasticsearchClient c = holder.getClient();
        if (c == null) {
            throw new EsUnavailableException("ES 客户端不可用，请先在索引管理页点击“重新连接”");
        }
        return c;
    }

    /**
     * 取 client 并确保本引擎使用的索引已 ensure（懒初始化）。
     * 任一失败抛 {@link EsUnavailableException} → 500。
     */
    protected ElasticsearchClient requireReady() {
        ElasticsearchClient c = clientOrThrow();
        if (!holder.ensureIndex(indexName)) {
            throw new EsUnavailableException("ES 索引未就绪：" + indexName);
        }
        return c;
    }

    @Override
    public org.farm2.search.api.response.SearchResponse search(SearchRequest request) {
        PageRequest page = request.page() != null ? request.page() : new PageRequest(1, 10);
        if (page.page() <= 0 || page.pageSize() <= 0) {
            return org.farm2.search.api.response.SearchResponse.empty(page);
        }

        Query query = buildQuery(request);
        List<SortOptions> sort = EsSortMapper.map(request.sorts());
        int window = Math.max(page.candidateWindow(), page.offset() + page.pageSize());
        HighlightOptions hl = request.highlight();
        ElasticsearchClient client = requireReady();

        try {
            SearchResponse<Map> resp = client.search(s -> {
                s.index(indexName)
                        .from(0)
                        .size(window)
                        .trackTotalHits(t -> t.count(window))
                        .query(query);
                if (!sort.isEmpty()) {
                    s.sort(sort);
                }
                if (hl != null && hl.enabled() && !hl.fields().isEmpty()) {
                    final String preTag = hl.preTag();
                    final String postTag = hl.postTag();
                    // 注意：ES 的 number_of_fragments=0 表示"不分片、返回整个字段"，会把整篇正文当摘要返回，
                    // fragment_size 也随之失效（这正是早期摘要过长的原因）。这里取 1 个片段，
                    // 与 LuceneHighlighter 的 getBestTextFragments(...,1)+SimpleFragmenter(128) 语义对齐。
                    final int fragmentSize = Math.max(1, hl.fragmentSize());
                    s.highlight(h -> {
                        h.preTags(preTag).postTags(postTag);
                        for (String f : hl.fields()) {
                            h.fields(f, hf -> hf.numberOfFragments(1).fragmentSize(fragmentSize));
                        }
                        return h;
                    });
                }
                return s;
            }, Map.class);

            // 后置过滤：保留通过 DocFilter 的候选及其字段快照（保持 ES 排序顺序）。
            List<Hit<Map>> accepted = new ArrayList<>();
            List<Map<String, Object>> snapshots = new ArrayList<>();
            for (Hit<Map> hit : resp.hits().hits()) {
                Map<String, Object> snapshot = EsResultProcessor.toSource(hit);
                if (request.postFilter() != null && !request.postFilter().handle(snapshot)) {
                    continue;
                }
                accepted.add(hit);
                snapshots.add(snapshot);
            }

            long totalSize;
            org.farm2.search.api.response.TotalRelation relation;
            if (request.postFilter() == null) {
                TotalHits th = resp.hits().total();
                if (th == null) {
                    totalSize = accepted.size();
                    relation = org.farm2.search.api.response.TotalRelation.EQUAL_TO;
                } else {
                    totalSize = th.value();
                    relation = th.relation() == TotalHitsRelation.Eq
                            ? org.farm2.search.api.response.TotalRelation.EQUAL_TO
                            : org.farm2.search.api.response.TotalRelation.GREATER_THAN_OR_EQUAL_TO;
                }
            } else {
                totalSize = accepted.size();
                // 原始候选填满窗口：窗口外可能还有更多，totalSize 是下界
                relation = resp.hits().hits().size() >= window
                        ? org.farm2.search.api.response.TotalRelation.GREATER_THAN_OR_EQUAL_TO
                        : org.farm2.search.api.response.TotalRelation.EQUAL_TO;
            }

            int totalPage = page.pageSize() > 0
                    ? (int) ((totalSize + page.pageSize() - 1) / page.pageSize()) : 0;

            List<SearchHit> hits = readPage(accepted, page, hl);

            List<ResultTag> tags = (request.tagAggregationField() != null)
                    ? EsResultProcessor.aggregateTags(snapshots,
                            request.tagAggregationField(), request.tagKeyField())
                    : List.of();

            return new org.farm2.search.api.response.SearchResponse(
                    totalSize, relation, page.page(), page.pageSize(), totalPage,
                    hits, tags, null, null);
        } catch (IOException e) {
            throw new RuntimeException("ES 检索失败：" + indexName, e);
        }
    }

    /**
     * 服务端 terms 聚合：统计单值精确字段（keyword）各 term 的文档数，用于仪表盘类型分布。
     * size(0) 不取命中，只取聚合结果；要求字段为 keyword，分词字段结果无意义。
     */
    @Override
    public Map<String, Long> termCounts(String field) {
        ElasticsearchClient client = requireReady();
        try {
            SearchResponse<Void> resp = client.search(s -> s
                            .index(indexName)
                            .size(0)
                            .trackTotalHits(t -> t.count(0))
                            .aggregations("termCounts",
                                    a -> a.terms(t -> t.field(field).size(100))),
                    Void.class);
            Map<String, Long> counts = new LinkedHashMap<>();
            if (resp.aggregations() != null) {
                var agg = resp.aggregations().get("termCounts");
                if (agg != null && agg.sterms() != null) {
                    for (var bucket : agg.sterms().buckets().array()) {
                        counts.put(bucket.key().stringValue(), bucket.docCount());
                    }
                }
            }
            return counts;
        } catch (IOException e) {
            throw new RuntimeException("ES termCounts 失败：" + indexName, e);
        }
    }

    /**
     * 构造 ES 查询。顶层 clauses 以 must 组合（AND 语义），空则 match_all。
     * 子类（混合引擎）可复用单个子句的翻译，但不使用本方法构造顶层。
     */
    protected Query buildQuery(SearchRequest request) {
        if (request.clauses() == null || request.clauses().isEmpty()) {
            return Query.of(q -> q.matchAll(m -> m));
        }
        if (request.clauses().size() == 1) {
            return EsQueryTranslator.translate(request.clauses().get(0));
        }
        List<Query> musts = new ArrayList<>(request.clauses().size());
        for (var c : request.clauses()) {
            musts.add(EsQueryTranslator.translate(c));
        }
        return Query.of(q -> q.bool(b -> b.must(musts)));
    }

    private List<SearchHit> readPage(List<Hit<Map>> accepted, PageRequest page, HighlightOptions hl) {
        int from = page.offset();
        if (from >= accepted.size()) {
            return List.of();
        }
        int to = Math.min(from + page.pageSize(), accepted.size());
        List<SearchHit> hits = new ArrayList<>(to - from);
        for (int i = from; i < to; i++) {
            hits.add(EsResultProcessor.toHit(accepted.get(i), hl));
        }
        return hits;
    }
}
