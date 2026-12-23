package org.farm2.search.api.query;

/**
 * 布尔子句的出现方式，对齐 Lucene BooleanClause.Occur 与 ES bool query 的四段子句。
 */
public enum BoolOccur {
    /** 必须满足，参与打分（Lucene MUST / ES must）。 */
    MUST,
    /** 至少满足 minimumShouldMatch 个，参与打分（Lucene SHOULD / ES should）。 */
    SHOULD,
    /** 必须满足，不参与打分、可缓存（Lucene FILTER / ES filter）。结构化过滤优先用此。 */
    FILTER,
    /** 必须不满足（Lucene MUST_NOT / ES must_not）。 */
    MUST_NOT
}
