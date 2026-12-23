package org.farm2.search.api.query;


import java.util.List;
import java.util.Map;

/**
 * 多字段全文匹配。对应 Lucene MultiFieldQueryParser、ES multi_match。
 * <p>
 * 这是主检索的核心子句：把所有搜索词放在一个子句里，由 {@link #operator()} 决定
 * OR（宽松，默认）或 AND（收紧）。旧实现"每个词一个 rule 再 MUST 组合"导致强制 AND，
 * 新实现用单个 MultiMatchClause 修复召回问题。
 *
 * @param fields   参与匹配的字段
 * @param text     搜索文本（多词以空格分隔；分词由分析器完成）
 * @param boosts   字段权重，key 为字段名、value 为权重（如 title=2.0）；可为空
 * @param operator OR/AND，默认 OR
 */
public record MultiMatchClause(List<String> fields,
                               String text,
                               Map<String, Float> boosts,
                               MatchOperator operator) implements QueryClause {

    public MultiMatchClause(List<String> fields, String text, Map<String, Float> boosts) {
        this(fields, text, boosts, MatchOperator.OR);
    }
}
