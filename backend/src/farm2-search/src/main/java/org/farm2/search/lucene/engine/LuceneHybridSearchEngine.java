package org.farm2.search.lucene.engine;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.TopDocs;
import org.farm2.search.api.HybridSearchEngine;
import org.farm2.search.api.request.HybridSearchRequest;
import org.farm2.search.api.request.PageRequest;
import org.farm2.search.api.request.RrfOptions;
import org.farm2.search.api.response.SearchHit;
import org.farm2.search.api.response.SearchResponse;
import org.farm2.search.api.response.TotalRelation;
import org.farm2.search.api.query.QueryClause;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RAG 混合检索引擎：文本全文路 + 向量 kNN 路，用 RRF（Reciprocal Rank Fusion）融合排序。
 *
 * <p>从旧 {@code Farm2LuceneRagSearchImpl} 抽取并改进：
 * <ul>
 *   <li>读走 SearcherManager，无 static 锁；Analyzer 单例；</li>
 *   <li>过滤条件以 FILTER 同时作用于两路，不参与打分、可缓存；</li>
 *   <li>后置权限过滤在融合前对各路单独执行；</li>
 *   <li>RRF 参数来自 {@link RrfOptions}（K=60，窗口 500，与旧实现一致）；</li>
 *   <li>支持分页（旧实现固定返回第 1 页 200 条）。</li>
 * </ul>
 */
public class LuceneHybridSearchEngine extends LuceneSearchEngine implements HybridSearchEngine {

    private static final Logger log = LoggerFactory.getLogger(LuceneHybridSearchEngine.class);

    public LuceneHybridSearchEngine(LuceneIndexAccessHolder accessHolder, LuceneAnalyzerProvider analyzerProvider) {
        super(accessHolder, analyzerProvider);
    }

    @Override
    public SearchResponse hybridSearch(HybridSearchRequest request) {
        PageRequest page = request.page() != null ? request.page() : new PageRequest(1, 10);
        RrfOptions rrf = request.rrf() != null ? request.rrf() : RrfOptions.defaults();

        Analyzer queryAnalyzer = analyzerProvider.getQueryAnalyzer();
        Analyzer indexAnalyzer = analyzerProvider.getIndexAnalyzer();
        Query filterQuery = buildFilterQuery(request.filterClauses(), queryAnalyzer, indexAnalyzer);

        // 入口取一次 access 引用，避免 reload swap 撕裂
        LuceneIndexAccess access = accessHolder.getCurrent();

        IndexSearcher searcher = null;
        try {
            searcher = access.acquire();

            // 两路分别检索 rrfWindow 条候选（过滤条件下推，后置权限再过滤）
            List<RankedDoc> textHits = (request.textClause() != null)
                    ? runLeg(searcher, request.textClause(), filterQuery, queryAnalyzer, indexAnalyzer, rrf.rankWindowSize(), request.postFilter(), true)
                    : List.of();
            List<RankedDoc> vectorHits = (request.vectorClause() != null)
                    ? runLeg(searcher, request.vectorClause(), filterQuery, queryAnalyzer, indexAnalyzer, rrf.rankWindowSize(), request.postFilter(), false)
                    : List.of();

            // RRF 融合：同 docId 出现在两路时，合并两路排名
            Map<Integer, RankedDoc> merged = new HashMap<>();
            for (RankedDoc d : textHits) {
                merged.put(d.docId, d);
            }
            for (RankedDoc v : vectorHits) {
                RankedDoc existing = merged.get(v.docId);
                if (existing != null) {
                    existing.vectorRank = v.vectorRank;
                } else {
                    merged.put(v.docId, v);
                }
            }
            for (RankedDoc d : merged.values()) {
                d.rrfScore = rrf.score(d.textRank, d.vectorRank);
            }

            List<RankedDoc> sorted = new ArrayList<>(merged.values());
            sorted.sort(Comparator.comparingDouble((RankedDoc d) -> d.rrfScore).reversed());

            long totalSize = sorted.size();
            // RRF 在内存中完成，候选窗口内的全部已融合；超出 rrfWindow 的部分不在候选中，标记为下界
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
                    Document doc = searcher.doc(sorted.get(i).docId);
                    Map<String, Object> fields = LuceneFields.toMap(doc);
                    fields.put("hybrid_score", sorted.get(i).rrfScore);
                    hits.add(new SearchHit(fields, (float) sorted.get(i).rrfScore));
                }
            }

            return new SearchResponse(totalSize, relation, page.page(), page.pageSize(), totalPage,
                    hits, List.of(), "HYBRID", "混合检索 (文本 + 向量)");
        } catch (IOException e) {
            throw new RuntimeException("Lucene 混合检索失败：" + access.getIndexPath(), e);
        } finally {
            if (searcher != null) {
                try {
                    access.release(searcher);
                } catch (IOException e) {
                    log.warn("释放 IndexSearcher 失败", e);
                }
            }
        }
    }

    /** 一路检索：主查询 + 过滤，取候选并执行后置过滤，返回带排名的文档。 */
    private List<RankedDoc> runLeg(IndexSearcher searcher, QueryClause main, Query filterQuery,
                                   Analyzer queryAnalyzer, Analyzer indexAnalyzer, int window,
                                   org.farm2.search.api.DocFilter postFilter, boolean isText) throws IOException {
        Query mainQuery = LuceneQueryTranslator.translate(main, queryAnalyzer, indexAnalyzer);
        Query finalQuery;
        if (filterQuery != null) {
            BooleanQuery.Builder b = new BooleanQuery.Builder();
            b.add(mainQuery, BooleanClause.Occur.MUST);
            b.add(filterQuery, BooleanClause.Occur.FILTER);
            finalQuery = b.build();
        } else {
            finalQuery = mainQuery;
        }
        TopDocs topDocs = searcher.search(finalQuery, window);
        List<RankedDoc> result = new ArrayList<>();
        int validRank = 0;
        for (ScoreDoc sd : topDocs.scoreDocs) {
            if (postFilter != null) {
                Document doc = searcher.doc(sd.doc);
                if (!postFilter.handle(LuceneFields.toMap(doc))) {
                    continue;
                }
            }
            validRank++;
            if (isText) {
                result.add(new RankedDoc(sd.doc, validRank, Integer.MAX_VALUE));
            } else {
                result.add(new RankedDoc(sd.doc, Integer.MAX_VALUE, validRank));
            }
        }
        return result;
    }

    private Query buildFilterQuery(List<QueryClause> filters, Analyzer queryAnalyzer, Analyzer indexAnalyzer) {
        if (filters == null || filters.isEmpty()) {
            return null;
        }
        if (filters.size() == 1) {
            return LuceneQueryTranslator.translate(filters.get(0), queryAnalyzer, indexAnalyzer);
        }
        BooleanQuery.Builder b = new BooleanQuery.Builder();
        for (QueryClause f : filters) {
            b.add(LuceneQueryTranslator.translate(f, queryAnalyzer, indexAnalyzer), BooleanClause.Occur.FILTER);
        }
        return b.build();
    }

    private static final class RankedDoc {
        final int docId;
        int textRank;
        int vectorRank;
        double rrfScore;

        RankedDoc(int docId, int textRank, int vectorRank) {
            this.docId = docId;
            this.textRank = textRank;
            this.vectorRank = vectorRank;
        }
    }
}
