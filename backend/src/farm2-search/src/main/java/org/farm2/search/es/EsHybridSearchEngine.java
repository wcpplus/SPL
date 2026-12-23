package org.farm2.search.es;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.Hit;
import org.farm2.search.api.HybridSearchEngine;
import org.farm2.search.api.request.HybridSearchRequest;
import org.farm2.search.api.request.PageRequest;
import org.farm2.search.api.request.RrfOptions;
import org.farm2.search.api.response.SearchHit;
import org.farm2.search.api.response.TotalRelation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RAG 混合检索引擎：文本全文路 + 向量 kNN 路，客户端 RRF 融合。
 *
 * <p>对齐 {@code org.farm2.search.lucene.engine.LuceneHybridSearchEngine}：
 * <ul>
 *   <li>文本路：textClause 作为 must、filterClauses 作为 filter，取 {@code rankWindowSize} 条；</li>
 *   <li>向量路：ES top-level knn，k 取 {@code VectorClause.k}、num_candidates 取
 *       {@code max(k, numCandidates)}（与 Lucene KnnFloatVectorQuery 一致），filter 下推；</li>
 *   <li>后置权限过滤在融合前对各路单独执行，<b>有效排名</b>只计通过过滤的文档；</li>
 *   <li>RRF 公式 {@code 1/(k+textRank) + 1/(k+vectorRank)}，缺失路排名为 {@link Integer#MAX_VALUE}（不计分）；
 *       默认 K=60、窗口 500；</li>
 *   <li>两路按 {@code _id}（=文档主键 id）合并；同 id 出现在两路时合并排名；</li>
 *   <li>任一路返回数达到其候选上限时 totalRelation=GTE。</li>
 * </ul>
 *
 * <p>选择客户端 RRF 而非 ES 原生 rrf retriever，是为了与 Lucene 的排名/后置过滤口径逐字节一致，
 * 保证两个后端可互相切换。
 */
public class EsHybridSearchEngine extends EsSearchEngine implements HybridSearchEngine {

    private static final Logger log = LoggerFactory.getLogger(EsHybridSearchEngine.class);

    public EsHybridSearchEngine(EsClientHolder holder, String indexName) {
        super(holder, indexName);
    }

    @Override
    public org.farm2.search.api.response.SearchResponse hybridSearch(HybridSearchRequest request) {
        PageRequest page = request.page() != null ? request.page() : new PageRequest(1, 10);
        RrfOptions rrf = request.rrf() != null ? request.rrf() : RrfOptions.defaults();
        co.elastic.clients.elasticsearch.ElasticsearchClient client = requireReady();

        Query filterQuery = EsQueryTranslator.combineFilters(request.filterClauses());

        try {
            List<RankedDoc> textHits = (request.textClause() != null)
                    ? runTextLeg(client, request.textClause(), filterQuery, rrf.rankWindowSize(), request.postFilter())
                    : List.of();
            List<RankedDoc> vectorHits = (request.vectorClause() != null)
                    ? runVectorLeg(client, request.vectorClause(), filterQuery, request.postFilter())
                    : List.of();

            // RRF 融合：同 _id 出现在两路时合并两路排名
            Map<String, RankedDoc> merged = new HashMap<>();
            for (RankedDoc d : textHits) {
                merged.put(d.id, d);
            }
            for (RankedDoc v : vectorHits) {
                RankedDoc existing = merged.get(v.id);
                if (existing != null) {
                    existing.vectorRank = v.vectorRank;
                } else {
                    merged.put(v.id, v);
                }
            }
            for (RankedDoc d : merged.values()) {
                d.rrfScore = rrf.score(d.textRank, d.vectorRank);
            }

            List<RankedDoc> sorted = new ArrayList<>(merged.values());
            sorted.sort(Comparator.comparingDouble((RankedDoc d) -> d.rrfScore).reversed());

            long totalSize = sorted.size();
            TotalRelation relation = (textHits.size() >= rrf.rankWindowSize()
                    || vectorHits.size() >= rrf.rankWindowSize())
                    ? TotalRelation.GREATER_THAN_OR_EQUAL_TO : TotalRelation.EQUAL_TO;

            int totalPage = page.pageSize() > 0
                    ? (int) ((totalSize + page.pageSize() - 1) / page.pageSize()) : 0;

            int from = page.offset();
            int to = Math.min(from + page.pageSize(), sorted.size());
            List<SearchHit> hits = new ArrayList<>(Math.max(0, to - from));
            if (from < sorted.size()) {
                for (int i = from; i < to; i++) {
                    RankedDoc d = sorted.get(i);
                    Map<String, Object> fields = new java.util.LinkedHashMap<>(d.source);
                    fields.put("hybrid_score", d.rrfScore);
                    hits.add(new SearchHit(fields, (float) d.rrfScore));
                }
            }

            return new org.farm2.search.api.response.SearchResponse(
                    totalSize, relation, page.page(), page.pageSize(), totalPage,
                    hits, List.of(), "HYBRID", "混合检索 (文本 + 向量)");
        } catch (IOException e) {
            throw new RuntimeException("ES 混合检索失败：" + indexName, e);
        }
    }

    /** 文本路：must(textClause) + filter，取 window 条，执行后置过滤后按有效排名返回。 */
    private List<RankedDoc> runTextLeg(co.elastic.clients.elasticsearch.ElasticsearchClient client,
                                       org.farm2.search.api.query.QueryClause main, Query filterQuery,
                                       int window, org.farm2.search.api.DocFilter postFilter) throws IOException {
        Query mainQuery = EsQueryTranslator.translate(main);
        Query finalQuery;
        if (filterQuery != null) {
            List<Query> must = new ArrayList<>(2);
            must.add(mainQuery);
            finalQuery = Query.of(q -> q.bool(b -> b.must(must).filter(filterQuery)));
        } else {
            finalQuery = mainQuery;
        }
        SearchResponse<Map> resp = client.search(s -> s
                .index(indexName)
                .from(0).size(window)
                .trackTotalHits(t -> t.enabled(false))
                .query(finalQuery), Map.class);

        List<RankedDoc> result = new ArrayList<>();
        int validRank = 0;
        for (Hit<Map> hit : resp.hits().hits()) {
            Map<String, Object> source = EsResultProcessor.toSource(hit);
            if (postFilter != null && !postFilter.handle(source)) {
                continue;
            }
            validRank++;
            result.add(new RankedDoc(hit.id(), source, validRank, Integer.MAX_VALUE));
        }
        return result;
    }

    /** 向量路：top-level knn（filter 下推），k/num_candidates 对齐 Lucene KnnFloatVectorQuery；后置过滤按有效排名。 */
    private List<RankedDoc> runVectorLeg(co.elastic.clients.elasticsearch.ElasticsearchClient client,
                                         org.farm2.search.api.query.VectorClause v, Query filterQuery,
                                         org.farm2.search.api.DocFilter postFilter) throws IOException {
        int k = v.k();
        int numCandidates = v.numCandidates() != null ? Math.max(k, v.numCandidates()) : k;
        float[] vector = v.vector();
        List<Float> vec = new ArrayList<>(vector.length);
        for (float f : vector) {
            vec.add(f);
        }

        SearchResponse<Map> resp = client.search(s -> {
            s.index(indexName)
                    .from(0).size(k)
                    .trackTotalHits(t -> t.enabled(false))
                    .knn(knn -> {
                        knn.field(v.field())
                                .queryVector(vec)
                                .k(k)
                                .numCandidates(numCandidates);
                        if (filterQuery != null) {
                            knn.filter(filterQuery);
                        }
                        return knn;
                    });
            return s;
        }, Map.class);

        List<RankedDoc> result = new ArrayList<>();
        int validRank = 0;
        for (Hit<Map> hit : resp.hits().hits()) {
            Map<String, Object> source = EsResultProcessor.toSource(hit);
            if (postFilter != null && !postFilter.handle(source)) {
                continue;
            }
            validRank++;
            result.add(new RankedDoc(hit.id(), source, Integer.MAX_VALUE, validRank));
        }
        return result;
    }

    private static final class RankedDoc {
        final String id;
        final Map<String, Object> source;
        int textRank;
        int vectorRank;
        double rrfScore;

        RankedDoc(String id, Map<String, Object> source, int textRank, int vectorRank) {
            this.id = id;
            this.source = source;
            this.textRank = textRank;
            this.vectorRank = vectorRank;
        }
    }
}
