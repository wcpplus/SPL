package org.farm2.search.api.query;


/**
 * 布尔子句中的一条：子句 + 出现方式。
 *
 * @param clause 子句
 * @param occur  MUST/SHOULD/FILTER/MUST_NOT
 */
public record ClauseEntry(QueryClause clause, BoolOccur occur) {

    public static ClauseEntry must(QueryClause clause) {
        return new ClauseEntry(clause, BoolOccur.MUST);
    }

    public static ClauseEntry should(QueryClause clause) {
        return new ClauseEntry(clause, BoolOccur.SHOULD);
    }

    public static ClauseEntry filter(QueryClause clause) {
        return new ClauseEntry(clause, BoolOccur.FILTER);
    }

    public static ClauseEntry mustNot(QueryClause clause) {
        return new ClauseEntry(clause, BoolOccur.MUST_NOT);
    }
}
