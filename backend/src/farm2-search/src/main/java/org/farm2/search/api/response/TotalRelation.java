package org.farm2.search.api.response;

/**
 * totalSize 与真实命中总数的关系。
 * <p>
 * 当存在后置权限过滤或引擎对命中数做了截断时，totalSize 可能是下界而非精确值。
 */
public enum TotalRelation {
    /** totalSize 是精确命中总数。 */
    EQUAL_TO,
    /** totalSize 是下界，真实命中数 ≥ totalSize（"至少 N 条"）。 */
    GREATER_THAN_OR_EQUAL_TO
}
