package org.farm2.search.api.query;

/**
 * 单值精确匹配。字段须为 KEYWORD。对应 Lucene TermQuery、ES term。
 *
 * @param field 字段名
 * @param value 精确值（tagKeys 请在写入/查询端统一小写）
 */
public record TermClause(String field, String value) implements QueryClause {
}
