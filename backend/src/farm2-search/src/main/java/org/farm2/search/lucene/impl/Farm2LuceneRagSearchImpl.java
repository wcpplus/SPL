package org.farm2.search.lucene.impl;

import org.farm2.search.lucene.inter.Farm2LuceneFilterInter;
import org.farm2.search.lucene.inter.Farm2LuceneRagSearchInter;
import org.farm2.search.lucene.query.DocumentQuery;
import org.farm2.search.lucene.query.DocumentRule;
import org.farm2.search.lucene.query.rule.DocumentRuleByMultiFieldWithBoost;
import org.farm2.search.lucene.query.rule.DocumentRuleByVector;
import org.farm2.search.lucene.result.DocumentResult;
import lombok.extern.slf4j.Slf4j;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.StoredField;
import org.apache.lucene.index.*;
import org.apache.lucene.search.*;
import org.apache.lucene.store.FSDirectory;
import org.wltea.analyzer.lucene.IKAnalyzer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.*;

// 【重要修改】实现 AutoCloseable 以便管理资源
/** @deprecated 请使用 org.farm2.search.api 检索引擎抽象层（SearchEngineManager/QueryClause/IndexDocument）。旧实现保留以兼容测试，两个版本后移除。 */
@Deprecated
@Slf4j
public class Farm2LuceneRagSearchImpl implements Farm2LuceneRagSearchInter, AutoCloseable {
    private final String indexPath;
    private final FSDirectory directory; // 【修复】持有 Directory 引用以便关闭
    private volatile DirectoryReader reader; // 【修复】使用 volatile 保证可见性

    // 【优化】调大候选集，防止高过滤率导致最终结果不足
    // 假设最终需要 200 条，过滤率可能高达 80%，则 500 是安全的下限
    private static final int CANDIDATE_SIZE = 500;
    private static final int RESULT_SIZE_MAX = 200;

    static {
        // 【修复】提高 Lucene BooleanQuery 子句上限，防止长文本分词后超过默认 1024 的限制
        IndexSearcher.setMaxClauseCount(4096);
    }

    public Farm2LuceneRagSearchImpl(String indexPath) {
        this.indexPath = indexPath;
        try {
            this.directory = FSDirectory.open(Paths.get(indexPath));
            this.reader = DirectoryReader.open(directory);
            // 不再持有 searcher 成员变量
        } catch (IOException e) {
            throw new RuntimeException("Failed to initialize Lucene index: " + indexPath, e);
        }
    }

    /**
     * 刷新索引（当索引更新后调用）
     * 线程安全：DirectoryReader.openIfChanged 返回新实例，替换 volatile 引用
     */
    public void refreshIndex() throws IOException {
        DirectoryReader newReader = DirectoryReader.openIfChanged(this.reader);
        if (newReader != null) {
            DirectoryReader oldReader = this.reader;
            this.reader = newReader; // 原子替换
            // 关闭旧 Reader 释放资源
            try {
                oldReader.close();
            } catch (IOException e) {
                log.warn("Error closing old reader", e);
            }
            log.info("Lucene index refreshed successfully.");
        }
    }

    @Override
    public DocumentResult search(DocumentRuleByMultiFieldWithBoost wordRule,
                                 DocumentRuleByVector vectorRule,
                                 List<DocumentRule> rules,
                                 Farm2LuceneFilterInter filter) {
        // 【修复】每次请求创建新的 IndexSearcher，这是 Lucene 推荐做法，轻量且线程安全
        IndexSearcher currentSearcher = new IndexSearcher(this.reader);

        try (Analyzer analyzer = new IKAnalyzer(false)) { // 确保 Analyzer 关闭
            long startTime = System.currentTimeMillis();


            log.info("混合检索开始：wordRule={}, vectorRule={}, rules={}",
                    wordRule != null ? "enabled" : "disabled",
                    vectorRule != null ? "enabled" : "disabled",
                    rules != null ? rules.size() : 0);


            Map<String, DocumentWithScores> textResultsMap = executeTextQuery(currentSearcher, wordRule, rules, analyzer, filter);
            Map<String, DocumentWithScores> vectorResultsMap = executeVectorQuery(currentSearcher, vectorRule, rules, analyzer, filter);
            log.info("召回结果：文本召回 {} 条，向量召回 {} 条", textResultsMap.size(), vectorResultsMap.size());

            Map<String, DocumentWithScores> mergedResults = mergeAndRerank(textResultsMap, vectorResultsMap);
            log.info("合并去重后：{} 条", mergedResults.size());


            List<DocumentWithScores> sortedResults = sortByRRFScore(mergedResults);

            List<Document> finalResults = applyPagination(sortedResults, 1, RESULT_SIZE_MAX);
            long costTime = System.currentTimeMillis() - startTime;

            log.info("混合检索完成：最终返回 {} 条，耗时 {}ms", finalResults.size(), costTime);
            DocumentQuery mockQuery = createMockQuery(wordRule, vectorRule, rules, filter);

            DocumentResult result = new DocumentResult(finalResults, finalResults.size(), mockQuery, currentSearcher, null);
            result.setSearchType("HYBRID");
            result.setSearchTitle("混合检索 (文本 + 向量)");

            return result;

        } catch (Exception e) {
            log.error("Search failed", e);
            throw new RuntimeException("Search failed", e);
        }
        // currentSearcher 是轻量级视图，不需要关闭，生命周期跟随 reader
    }

    private Map<String, DocumentWithScores> executeTextQuery(IndexSearcher searcher,
                                                             DocumentRuleByMultiFieldWithBoost wordRule,
                                                             List<DocumentRule> rules,
                                                             Analyzer analyzer,
                                                             Farm2LuceneFilterInter filter) throws IOException {
        Map<String, DocumentWithScores> resultsMap = new HashMap<>(); // HashMap 性能更好

        if (wordRule == null) {
            return resultsMap;
        }

        BooleanQuery.Builder booleanQueryBuilder = new BooleanQuery.Builder();
        for (DocumentRule rule : rules) {
            if (rule.getQueryType().equals(DocumentRule.QueryType.LUCENE) && !(rule instanceof DocumentRuleByVector)) {
                // 使用 FILTER 提高性能且不干扰打分
                booleanQueryBuilder.add(rule.getQuery(analyzer), BooleanClause.Occur.FILTER);
            }
        }

        booleanQueryBuilder.add(wordRule.getQuery(analyzer), BooleanClause.Occur.MUST);
        Query finalQuery = booleanQueryBuilder.build();

        TopDocs topDocs = searcher.search(finalQuery, CANDIDATE_SIZE);

        int validRank = 0;
        for (ScoreDoc scoreDoc : topDocs.scoreDocs) {
            Document document = searcher.doc(scoreDoc.doc);

            String docId = getDocumentId(document);
            if (docId == null) {
                continue;
            }

            if (filter != null && !filter.handle(document)) {
                continue;
            }

            validRank++;
            resultsMap.put(docId, new DocumentWithScores(document, scoreDoc.score, validRank, Integer.MAX_VALUE));

            // 优化：当有效结果达到候选上限时停止，避免无效遍历
            if (validRank >= CANDIDATE_SIZE) {
                break;
            }
        }

        return resultsMap;
    }

    private Map<String, DocumentWithScores> executeVectorQuery(IndexSearcher searcher,
                                                               DocumentRuleByVector vectorRule,
                                                               List<DocumentRule> rules,
                                                               Analyzer analyzer,
                                                               Farm2LuceneFilterInter filter) throws IOException {
        Map<String, DocumentWithScores> resultsMap = new HashMap<>();

        if (vectorRule == null) {
            return resultsMap;
        }

        BooleanQuery.Builder booleanQueryBuilder = new BooleanQuery.Builder();
        for (DocumentRule rule : rules) {
            if (rule.getQueryType().equals(DocumentRule.QueryType.LUCENE) && !(rule instanceof DocumentRuleByVector)) {
                booleanQueryBuilder.add(rule.getQuery(analyzer), BooleanClause.Occur.FILTER);
            }
        }

        booleanQueryBuilder.add(vectorRule.getQuery(analyzer), BooleanClause.Occur.MUST);
        Query finalQuery = booleanQueryBuilder.build();

        TopDocs topDocs = searcher.search(finalQuery, CANDIDATE_SIZE);

        int validRank = 0;
        for (ScoreDoc scoreDoc : topDocs.scoreDocs) {
            Document document = searcher.doc(scoreDoc.doc);

            String docId = getDocumentId(document);
            if (docId == null) {
                continue;
            }

            if (filter != null && !filter.handle(document)) {
                continue;
            }

            validRank++;
            resultsMap.put(docId, new DocumentWithScores(document, scoreDoc.score, Integer.MAX_VALUE, validRank));

            if (validRank >= CANDIDATE_SIZE) {
                break;
            }
        }

        return resultsMap;
    }

    private Map<String, DocumentWithScores> mergeAndRerank(Map<String, DocumentWithScores> textResultsMap,
                                                           Map<String, DocumentWithScores> vectorResultsMap) {
        Map<String, DocumentWithScores> mergedMap = new HashMap<>(textResultsMap.size() + vectorResultsMap.size());

        for (Map.Entry<String, DocumentWithScores> entry : textResultsMap.entrySet()) {
            DocumentWithScores s = entry.getValue();
            mergedMap.put(entry.getKey(), new DocumentWithScores(s.document, s.textScore, s.textRank, Integer.MAX_VALUE));
        }

        for (Map.Entry<String, DocumentWithScores> entry : vectorResultsMap.entrySet()) {
            String docId = entry.getKey();
            DocumentWithScores s = entry.getValue();

            if (mergedMap.containsKey(docId)) {
                DocumentWithScores existing = mergedMap.get(docId);
                existing.vectorRank = s.vectorRank;
                existing.vectorScore = s.vectorScore;
            } else {
                mergedMap.put(docId, new DocumentWithScores(s.document, 0.0, Integer.MAX_VALUE, s.vectorRank));
            }
        }

        for (DocumentWithScores item : mergedMap.values()) {
            item.rrfScore = calculateRRF(item.textRank, item.vectorRank);
        }

        return mergedMap;
    }

    private double calculateRRF(int textRank, int vectorRank) {
        final int K = 60;
        double score = 0.0;
        if (textRank != Integer.MAX_VALUE) {
            score += 1.0 / (K + textRank);
        }
        if (vectorRank != Integer.MAX_VALUE) {
            score += 1.0 / (K + vectorRank);
        }
        return score;
    }

    private List<DocumentWithScores> sortByRRFScore(Map<String, DocumentWithScores> mergedResults) {
        List<DocumentWithScores> sortedList = new ArrayList<>(mergedResults.values());
        sortedList.sort((a, b) -> Double.compare(b.rrfScore, a.rrfScore));
        return sortedList;
    }

    private List<Document> applyPagination(List<DocumentWithScores> sortedResults, int page, int pageSize) {
        List<Document> paginatedResults = new ArrayList<>();
        int fromIndex = (page - 1) * pageSize;
        if (fromIndex >= sortedResults.size()) {
            return paginatedResults;
        }

        int toIndex = Math.min(fromIndex + pageSize, sortedResults.size());

        for (int i = fromIndex; i < toIndex; i++) {
            DocumentWithScores item = sortedResults.get(i);
            Document doc = item.document;

            // 添加混合分数供前端或调试使用
            doc.add(new StoredField("hybrid_score", item.rrfScore));
            paginatedResults.add(doc);
        }

        return paginatedResults;
    }

    private String getDocumentId(Document doc) {
        IndexableField idField = doc.getField("id");
        if (idField == null) {
            return null;
        }
        String idVal = idField.stringValue();
        if (idVal == null || idVal.trim().isEmpty()) {
            return null;
        }
        return idVal;
    }

    private DocumentQuery createMockQuery(DocumentRuleByMultiFieldWithBoost wordRule, DocumentRuleByVector vectorRule, List<DocumentRule> rules, Farm2LuceneFilterInter filter) {
        DocumentQuery query = new DocumentQuery();
        query.setPage(1);
        query.setPageSize(50);
        query.setAllSize(RESULT_SIZE_MAX);
        query.setHighlight(true);
        query.setHighlightLen(256);
        if (wordRule != null) query.addRule(wordRule);
        if (vectorRule != null) query.addRule(vectorRule);
        for (DocumentRule rule : rules) query.addRule(rule);
        query.setFilter(filter);
        return query;
    }

    /**
     * 【重要】资源清理方法
     * 在应用关闭时必须调用此方法，防止文件句柄泄漏
     */
    @Override
    public void close() throws IOException {
        if (reader != null) {
            reader.close();
        }
        if (directory != null) {
            directory.close();
        }
        log.info("Lucene resources closed for path: {}", indexPath);
    }

    private static class DocumentWithScores {
        Document document;
        double textScore;
        double vectorScore;
        double rrfScore;
        int textRank;
        int vectorRank;

        public DocumentWithScores(Document document, double textScore, int textRank, int vectorRank) {
            this.document = document;
            this.textScore = textScore;
            this.vectorScore = 0.0;
            this.rrfScore = 0.0;
            this.textRank = textRank;
            this.vectorRank = vectorRank;
        }
    }
}