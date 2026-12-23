package org.farm2.search.lucene.query.rule;

import org.farm2.search.lucene.query.DocumentRule;
import org.farm2.search.lucene.utils.FarmLuceneUtils;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.queryparser.classic.MultiFieldQueryParser;
import org.apache.lucene.queryparser.classic.ParseException;
import org.apache.lucene.search.Query;

import java.util.List;

/**
 * 多字段关键字查询（分词后查询）
 */
/** @deprecated 请使用 org.farm2.search.api 检索引擎抽象层（SearchEngineManager/QueryClause/IndexDocument）。旧实现保留以兼容测试，两个版本后移除。 */
@Deprecated
public class DocumentRuleByMultiField implements DocumentRule {

    private List<String> fields;
    private String queryStr;

    public DocumentRuleByMultiField(List<String> fields, String queryStr) {
        this.fields = fields;
        this.queryStr = FarmLuceneUtils.escapeSpecialCharacters(queryStr);
    }

    @Override
    public Query getQuery(Analyzer analyzer) {
        // 创建 MultiFieldQueryParser
        MultiFieldQueryParser parser = new MultiFieldQueryParser(fields.toArray(new String[fields.size()]), analyzer);
        try {
            return parser.parse(queryStr);
        } catch (ParseException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public QueryType getQueryType() {
        return QueryType.LUCENE;
    }
}
