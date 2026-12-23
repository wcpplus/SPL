package org.farm2.search.lucene.query;

import lombok.Data;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.search.Query;

/** @deprecated 请使用 org.farm2.search.api 检索引擎抽象层（SearchEngineManager/QueryClause/IndexDocument）。旧实现保留以兼容测试，两个版本后移除。 */
@Deprecated
public interface DocumentRule {

    public enum QueryType {
        //在lucene查询阶段解析
        LUCENE,
        //在lucene查询后进行过虑
        LIMIT
    }

    public Query getQuery(Analyzer analyzer);

    public QueryType getQueryType();
}
