package org.farm2.search.lucene.engine;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.MultiTerms;
import org.apache.lucene.index.Terms;
import org.apache.lucene.index.TermsEnum;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.MatchAllDocsQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.Sort;
import org.apache.lucene.search.SortField;
import org.apache.lucene.search.TopDocs;
import org.apache.lucene.search.TopFieldCollector;
import org.apache.lucene.search.TotalHits;
import org.apache.lucene.util.BytesRef;
import org.farm2.search.api.request.HighlightOptions;
import org.farm2.search.api.request.PageRequest;
import org.farm2.search.api.SearchEngine;
import org.farm2.search.api.response.SearchHit;
import org.farm2.search.api.request.SearchRequest;
import org.farm2.search.api.response.SearchResponse;
import org.farm2.search.api.response.TotalRelation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 基于 Lucene 的 {@link SearchEngine} 实现。
 *
 * <p>相对旧 {@code Farm2LuceneSearchImpl} 的改进：
 * <ul>
 *   <li>读走 {@link LuceneIndexAccess} 的 SearcherManager，<b>不与写互斥</b>，无 static 锁；</li>
 *   <li>查询翻译统一走 {@link LuceneQueryTranslator}，主全文用单个 MultiMatchClause(OR)，
 *       修复多词被强制 AND 的召回缺陷；</li>
 *   <li>排序下推 Lucene {@link Sort}（替代内存 List.sort 字符串比较）；</li>
 *   <li>totalSize 语义准确：无后置过滤时用引擎 totalHits；有后置过滤时统计通过过滤的数量，
 *       候选窗口截断时标记 GTE；</li>
 *   <li>高亮使用查询分析器单例（ik_smart）。</li>
 * </ul>
 */
public class LuceneSearchEngine implements SearchEngine {

    private static final Logger log = LoggerFactory.getLogger(LuceneSearchEngine.class);
    private static final int TAG_LIMIT = 30;

    /**
     * 持 holder 而非直接持 access，支持运行时 swap 引用（Lucene 模式 reload）。
     * 子类（LuceneHybridSearchEngine）通过继承复用此字段。
     */
    protected final LuceneIndexAccessHolder accessHolder;
    protected final LuceneAnalyzerProvider analyzerProvider;

    public LuceneSearchEngine(LuceneIndexAccessHolder accessHolder, LuceneAnalyzerProvider analyzerProvider) {
        this.accessHolder = accessHolder;
        this.analyzerProvider = analyzerProvider;
    }

    @Override
    public SearchResponse search(SearchRequest request) {
        PageRequest page = request.page() != null ? request.page() : new PageRequest(1, 10);
        if (page.page() <= 0 || page.pageSize() <= 0) {
            return SearchResponse.empty(page);
        }

        Analyzer queryAnalyzer = analyzerProvider.getQueryAnalyzer();
        Analyzer indexAnalyzer = analyzerProvider.getIndexAnalyzer();
        Query luceneQuery = buildQuery(request, queryAnalyzer);
        Sort luceneSort = buildSort(request);

        // 方法入口取一次 access 引用，后续统一用局部变量 ——
        // 避免 reload swap 后 in-flight 操作中途访问到不同 access 实例（swap 撕裂）。
        LuceneIndexAccess access = accessHolder.getCurrent();

        IndexSearcher searcher = null;
        try {
            searcher = access.acquire();

            // 候选窗口至少覆盖当前页，否则深页无数据
            int window = Math.max(page.candidateWindow(), page.offset() + page.pageSize());
            // totalHitsThreshold 取窗口大小即可，不为超出窗口的命中做精确计数：
            // 有后置过滤时 totalSize 本就按通过过滤的候选数计（窗口下界语义），用不上引擎精确总数；
            // 无后置过滤时返回 GTE 下界（与有过滤时的既有语义一致）。省掉大索引下的全量遍历计数。
            TopFieldCollector collector = TopFieldCollector.create(luceneSort, window, window);
            searcher.search(luceneQuery, collector);
            TopDocs topDocs = collector.topDocs();

            // 过滤/聚合阶段只加载必要字段：postFilter 声明的判定字段 + 标签聚合字段，
            // 避免对窗口内每条候选做全字段加载（正文等大字段反序列化是知识量大后的主要开销）；
            // 当前页命中的完整字段与高亮由 readPage 二次加载。
            Set<String> loopFields = resolveLoopFields(request);

            // 通过后置过滤的候选（保持 Lucene 排序顺序）。
            // acceptedDocs 存 docId，snapshots 存字段快照（供标签聚合与过滤判定）。
            List<Integer> acceptedDocs = new ArrayList<>();
            List<Map<String, Object>> snapshots = new ArrayList<>();
            for (ScoreDoc sd : topDocs.scoreDocs) {
                Document doc = loopFields != null ? searcher.doc(sd.doc, loopFields) : searcher.doc(sd.doc);
                Map<String, Object> snapshot = LuceneFields.toMap(doc);
                if (request.postFilter() != null && !request.postFilter().handle(snapshot)) {
                    continue;
                }
                acceptedDocs.add(sd.doc);
                snapshots.add(snapshot);
            }

            long totalSize;
            TotalRelation relation;
            if (request.postFilter() == null) {
                TotalHits th = topDocs.totalHits;
                totalSize = th.value;
                relation = th.relation == TotalHits.Relation.EQUAL_TO
                        ? TotalRelation.EQUAL_TO : TotalRelation.GREATER_THAN_OR_EQUAL_TO;
            } else {
                totalSize = acceptedDocs.size();
                // 候选窗口内被填满，可能还有更多命中外包在外，totalSize 是下界
                relation = topDocs.scoreDocs.length >= window
                        ? TotalRelation.GREATER_THAN_OR_EQUAL_TO : TotalRelation.EQUAL_TO;
            }

            int totalPage = page.pageSize() > 0
                    ? (int) ((totalSize + page.pageSize() - 1) / page.pageSize()) : 0;

            List<SearchHit> hits = readPage(searcher, luceneQuery, indexAnalyzer,
                    request, page, acceptedDocs);

            List<org.farm2.search.api.response.ResultTag> tags = (request.tagAggregationField() != null)
                    ? LuceneHighlighter.aggregateTags(snapshots, request.tagAggregationField(),
                            request.tagKeyField(), TAG_LIMIT)
                    : List.of();

            // searchType/searchTitle 是展示层概念，引擎不感知；由业务层在拿到结果后通过
            // DocumentResult 适配壳设置（见 LuceneResults.toDocumentResult）。
            return new SearchResponse(totalSize, relation, page.page(), page.pageSize(), totalPage,
                    hits, tags, null, null);
        } catch (IOException e) {
            throw new RuntimeException("Lucene 检索失败：" + access.getIndexPath(), e);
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

    /**
     * 统计单值精确字段（StringField）的各 term 文档数，用于仪表盘类型分布。
     *
     * <p>用 {@link MultiTerms} 汇总所有段的 term 字典；{@link TermsEnum#docFreq()} 即含该 term
     * 的文档数。要求字段为未分词的精确字段，分词字段会被切碎导致结果无意义。
     */
    @Override
    public Map<String, Long> termCounts(String field) {
        // 入口取一次 access 引用，避免 reload swap 撕裂
        LuceneIndexAccess access = accessHolder.getCurrent();
        IndexSearcher searcher = null;
        try {
            searcher = access.acquire();
            Terms terms = MultiTerms.getTerms(searcher.getIndexReader(), field);
            Map<String, Long> counts = new LinkedHashMap<>();
            if (terms == null) {
                return counts;
            }
            TermsEnum te = terms.iterator();
            BytesRef ref;
            while ((ref = te.next()) != null) {
                counts.put(ref.utf8ToString(), (long) te.docFreq());
            }
            return counts;
        } catch (IOException e) {
            throw new RuntimeException("Lucene termCounts 失败：" + access.getIndexPath(), e);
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

    /**
     * 构造 Lucene 查询。顶层 clauses 以 MUST 组合（AND 语义）；
     * 需要 SHOULD/FILTER 语义的调用方显式传 BoolClause。
     */
    protected Query buildQuery(SearchRequest request, Analyzer queryAnalyzer) {
        if (request.clauses() == null || request.clauses().isEmpty()) {
            return new MatchAllDocsQuery();
        }
        Analyzer indexAnalyzer = analyzerProvider.getIndexAnalyzer();
        if (request.clauses().size() == 1) {
            return LuceneQueryTranslator.translate(request.clauses().get(0), queryAnalyzer, indexAnalyzer);
        }
        BooleanQuery.Builder builder = new BooleanQuery.Builder();
        for (var clause : request.clauses()) {
            builder.add(LuceneQueryTranslator.translate(clause, queryAnalyzer, indexAnalyzer), BooleanClause.Occur.MUST);
        }
        return builder.build();
    }

    /**
     * 计算候选过滤/聚合循环需要加载的字段集合。
     *
     * @return null 表示全字段加载（postFilter 未声明所需字段时保守退化，行为同旧实现）；
     *         否则为 postFilter 声明字段与标签聚合字段的并集
     */
    private Set<String> resolveLoopFields(SearchRequest request) {
        Set<String> filterFields = request.postFilter() != null
                ? request.postFilter().requiredFields() : Set.of();
        if (filterFields == null) {
            return null;
        }
        Set<String> fields = new HashSet<>(filterFields);
        if (request.tagAggregationField() != null) {
            fields.add(request.tagAggregationField());
            if (request.tagKeyField() != null) {
                fields.add(request.tagKeyField());
            }
        }
        return fields;
    }

    private Sort buildSort(SearchRequest request) {
        if (request.sorts() == null || request.sorts().isEmpty()) {
            return Sort.RELEVANCE;
        }
        SortField[] fields = new SortField[request.sorts().size()];
        for (int i = 0; i < request.sorts().size(); i++) {
            org.farm2.search.api.request.SortField sf = request.sorts().get(i);
            boolean reverse = sf.desc();
            fields[i] = switch (sf.type()) {
                case SCORE -> SortField.FIELD_SCORE;
                case STRING -> new SortField(sf.field(), SortField.Type.STRING, reverse);
                case INT -> new SortField(sf.field(), SortField.Type.INT, reverse);
                case LONG -> new SortField(sf.field(), SortField.Type.LONG, reverse);
                case DOUBLE -> new SortField(sf.field(), SortField.Type.DOUBLE, reverse);
            };
        }
        return new Sort(fields);
    }

    private List<SearchHit> readPage(IndexSearcher searcher, Query luceneQuery, Analyzer indexAnalyzer,
                                     SearchRequest request, PageRequest page,
                                     List<Integer> acceptedDocs) throws IOException {
        int from = page.offset();
        if (from >= acceptedDocs.size()) {
            return List.of();
        }
        int to = Math.min(from + page.pageSize(), acceptedDocs.size());

        HighlightOptions hl = request.highlight();
        boolean doHighlight = hl != null && hl.enabled() && !hl.fields().isEmpty();

        List<SearchHit> hits = new ArrayList<>(to - from);
        for (int i = from; i < to; i++) {
            Document doc = searcher.doc(acceptedDocs.get(i));
            Map<String, Object> fields = doHighlight
                    ? LuceneHighlighter.toFields(doc, hl, luceneQuery, indexAnalyzer)
                    : LuceneFields.toMap(doc);
            hits.add(new SearchHit(fields, 0f));
        }
        return hits;
    }
}
