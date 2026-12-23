package org.farm2.search.api.query;

/**
 * 多词全文匹配的操作符。
 * <ul>
 *   <li>{@link #OR}：任一词命中即可（宽松，默认，召回优先）。</li>
 *   <li>{@link #AND}：所有词都要命中（收紧召回）。</li>
 * </ul>
 */
public enum MatchOperator {
    OR,
    AND
}
