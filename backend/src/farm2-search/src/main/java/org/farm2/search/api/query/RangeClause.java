package org.farm2.search.api.query;

/**
 * 词项范围查询。对应 Lucene TermRangeQuery、ES range。
 * <p>
 * 用于 etime（14 位时间串，字典序即时间序）等字符串范围字段。
 *
 * @param field        字段名
 * @param lower        下界（可为 null 表示不限）
 * @param upper        上界（可为 null 表示不限）
 * @param includeLower 是否包含下界
 * @param includeUpper 是否包含上界
 */
public record RangeClause(String field,
                          String lower, String upper,
                          boolean includeLower, boolean includeUpper) implements QueryClause {
}
