package org.farm2.search.lucene.query.rule;

import org.farm2.search.lucene.query.DocumentRule;
import org.farm2.search.lucene.query.DocumentRule.QueryType;
import org.farm2.search.lucene.utils.FarmLuceneUtils;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.queryparser.classic.MultiFieldQueryParser;
import org.apache.lucene.queryparser.classic.ParseException;
import org.apache.lucene.search.Query;

import java.io.IOException;
import java.io.StringReader;
import java.util.*;

/**
 * 多字段关键字查询（支持自定义权重）
 *
 * <p>适配了需要 Map<String, Float> 作为权重参数的 Lucene 版本</p>
 */
/** @deprecated 请使用 org.farm2.search.api 检索引擎抽象层（SearchEngineManager/QueryClause/IndexDocument）。旧实现保留以兼容测试，两个版本后移除。 */
@Deprecated
public class DocumentRuleByMultiFieldWithBoost implements DocumentRule {

    private final List<String> fields;
    private final String queryStr;
    private final Map<String, Float> boosts;

    /**
     * 构造器：带权重配置
     *
     * @param fields 字段列表
     * @param queryStr 查询字符串
     * @param boosts 字段权重映射表 (key=字段名, value=权重值)
     */
    public DocumentRuleByMultiFieldWithBoost(List<String> fields, String queryStr, Map<String, Float> boosts) {
        this.fields = fields;
        this.queryStr = FarmLuceneUtils.escapeSpecialCharacters(queryStr);
        // 确保 boosts 不为 null，防止后续空指针
        this.boosts = boosts != null ? boosts : new HashMap<>();
    }

    /**
     * 构造器：无权重配置 (兼容原有行为)
     */
    public DocumentRuleByMultiFieldWithBoost(List<String> fields, String queryStr) {
        this(fields, queryStr, null);
    }

    /**
     * 每个字段允许的最大 token 数，防止长文本分词后子句数量超过 Lucene 上限
     * 最终子句数 = MAX_TOKENS_PER_FIELD × fields.size()，应小于 IndexSearcher.maxClauseCount (4096)
     */
    private static final int MAX_TOKENS_PER_FIELD = 200;

    @Override
    public Query getQuery(Analyzer analyzer) {
        if (fields == null || fields.isEmpty()) {
            throw new IllegalArgumentException("Fields list cannot be empty");
        }

        // 1. 准备字段数组
        String[] fieldArray = fields.toArray(new String[0]);

        // 2. 对 queryStr 进行分词并截断，避免子句爆炸
        String safeQueryStr = truncateToTokenLimit(analyzer, queryStr, MAX_TOKENS_PER_FIELD);

        // 3. 直接使用 boosts Map；若为空，Lucene 内部默认权重 1.0
        MultiFieldQueryParser parser = new MultiFieldQueryParser(fieldArray, analyzer, this.boosts);

        try {
            return parser.parse(safeQueryStr);
        } catch (ParseException e) {
            throw new RuntimeException("Failed to parse lucene query: " + safeQueryStr, e);
        }
    }

    /**
     * 对查询字符串分词，最多保留 maxTokens 个 token，然后重新拼接为查询字符串。
     * 这样可以严格控制 MultiFieldQueryParser 生成的子句数量。
     */
    private static String truncateToTokenLimit(Analyzer analyzer, String text, int maxTokens) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        try {
            // 使用第一个字段名做分词（分词结果与字段无关，仅需 analyzer 逻辑）
            TokenStream tokenStream = analyzer.tokenStream("content", new StringReader(text));
            CharTermAttribute termAttr = tokenStream.addAttribute(CharTermAttribute.class);
            tokenStream.reset();

            List<String> tokens = new ArrayList<>(maxTokens);
            while (tokenStream.incrementToken() && tokens.size() < maxTokens) {
                tokens.add(termAttr.toString());
            }
            tokenStream.end();
            tokenStream.close();

            if (tokens.isEmpty()) {
                return text; // 分词失败时降级使用原始字符串
            }
            return String.join(" ", tokens);
        } catch (IOException e) {
            // 分词异常时降级使用原始字符串
            return text;
        }
    }

    @Override
    public QueryType getQueryType() {
        return QueryType.LUCENE;
    }
}