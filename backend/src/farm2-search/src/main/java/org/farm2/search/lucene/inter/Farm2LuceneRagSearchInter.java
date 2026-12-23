package org.farm2.search.lucene.inter;

import org.farm2.search.lucene.query.DocumentQuery;
import org.farm2.search.lucene.query.DocumentRule;
import org.farm2.search.lucene.query.rule.DocumentRuleByMultiFieldWithBoost;
import org.farm2.search.lucene.query.rule.DocumentRuleByVector;
import org.farm2.search.lucene.result.DocumentResult;

import java.util.List;

/** @deprecated 请使用 org.farm2.search.api 检索引擎抽象层（SearchEngineManager/QueryClause/IndexDocument）。旧实现保留以兼容测试，两个版本后移除。 */
@Deprecated
public interface Farm2LuceneRagSearchInter {

    /**
     * @param wordRule   全文检索条件
     * @param vectorRule 向量检索条件
     * @param rules
     * @param filter
     * @return
     */
    public DocumentResult search(DocumentRuleByMultiFieldWithBoost wordRule,
                                 DocumentRuleByVector vectorRule,
                                 List<DocumentRule> rules,
                                 Farm2LuceneFilterInter filter);

}
