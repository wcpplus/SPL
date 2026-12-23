package org.farm2.search.api.query;

import java.util.List;

/**
 * 多值精确匹配（IN 语义）：字段值命中 values 中任一即可。
 * 字段须为 KEYWORD。对应 Lucene TermsInSetQuery/BooleanQuery SHOULD、ES terms。
 * <p>
 * 用于 typeIds/tagKeys 过滤，以及 FQA/项目/课程等权限集合下推。
 *
 * @param field  字段名
 * @param values 候选值集合
 */
public record TermsClause(String field, List<String> values) implements QueryClause {
}
