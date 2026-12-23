package org.farm2.search.api.query;

import java.util.List;

/**
 * 布尔组合子句，可递归嵌套。对应 Lucene BooleanQuery、ES bool query。
 * <p>
 * 四段分别用 {@link ClauseEntry} 携带 MUST/SHOULD/FILTER/MUST_NOT；
 * {@code minimumShouldMatch} 控制 SHOULD 至少命中数（默认 0；当只有 SHOULD 无 MUST/FILTER 时，
 * 引擎实现应令其为 1，否则会匹配全部文档）。
 *
 * @param clauses              子句列表
 * @param minimumShouldMatch   SHOULD 至少满足数
 */
public record BoolClause(List<ClauseEntry> clauses,
                         int minimumShouldMatch) implements QueryClause {

    public BoolClause(List<ClauseEntry> clauses) {
        this(clauses, 0);
    }
}
