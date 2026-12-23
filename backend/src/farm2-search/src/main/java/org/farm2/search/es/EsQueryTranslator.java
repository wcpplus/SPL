package org.farm2.search.es;

import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.query_dsl.Operator;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import org.farm2.search.api.query.BoolClause;
import org.farm2.search.api.query.ClauseEntry;
import org.farm2.search.api.query.MatchOperator;
import org.farm2.search.api.query.MultiMatchClause;
import org.farm2.search.api.query.PhraseClause;
import org.farm2.search.api.query.QueryClause;
import org.farm2.search.api.query.RangeClause;
import org.farm2.search.api.query.TermClause;
import org.farm2.search.api.query.TermsClause;
import org.farm2.search.api.query.VectorClause;

import java.util.ArrayList;
import java.util.List;

/**
 * 把抽象层 {@link QueryClause} 翻译为 ES Java Client 的 {@link Query}。
 *
 * <p>语义对齐 {@code org.farm2.search.lucene.engine.LuceneQueryTranslator}：
 * <ul>
 *   <li>{@link MultiMatchClause} → {@code multi_match}，按 operator 设 AND/OR，字段权重编码为 {@code field^boost}。
 *       ES 会对 text 字段用 search_analyzer（ik_smart）分词，与 Lucene 查询分析器一致。</li>
 *   <li>{@link TermsClause} → {@code terms}；空集合 → {@code match_none}（对齐 Lucene MatchNoDocsQuery）。</li>
 *   <li>{@link PhraseClause} → {@code match_phrase}（slop 透传）；多字段 bool.should + min 1。</li>
 *   <li>{@link RangeClause} → {@code range}，includeLower/includeUpper 决定 gte/gt、lte/lt。</li>
 *   <li>{@link BoolClause} 递归；纯 SHOULD 无 MUST/FILTER 时 minimumShouldMatch=max(1,given)，
 *       避免匹配全部（与 Lucene 同）。</li>
 * </ul>
 *
 * <p>{@link VectorClause} 不在此翻译：ES 的 kNN 是 search 请求的独立 knn 选项，由
 * {@link EsHybridSearchEngine} 直接构造，不能放进 bool query。若误传入此方法抛异常。
 */
final class EsQueryTranslator {

    private EsQueryTranslator() {
    }

    static Query translate(QueryClause clause) {
        if (clause instanceof TermClause t) {
            return term(t.field(), t.value());
        }
        if (clause instanceof TermsClause t) {
            return terms(t.field(), t.values());
        }
        if (clause instanceof MultiMatchClause m) {
            return multiMatch(m);
        }
        if (clause instanceof PhraseClause p) {
            return phrase(p);
        }
        if (clause instanceof RangeClause r) {
            return range(r);
        }
        if (clause instanceof VectorClause) {
            throw new IllegalArgumentException(
                    "VectorClause 必须通过 ES kNN search 选项执行，不能翻译为普通 Query");
        }
        if (clause instanceof BoolClause b) {
            return bool(b);
        }
        throw new IllegalArgumentException("不支持的 QueryClause 类型：" + clause.getClass());
    }

    private static Query term(String field, String value) {
        return Query.of(q -> q.term(t -> t.field(field).value(FieldValue.of(value))));
    }

    private static Query terms(String field, List<String> values) {
        if (values == null || values.isEmpty()) {
            return Query.of(q -> q.matchNone(mn -> mn));
        }
        List<FieldValue> fvs = new ArrayList<>(values.size());
        for (String v : values) {
            fvs.add(FieldValue.of(v));
        }
        return Query.of(q -> q.terms(t -> t.field(field).terms(tv -> tv.value(fvs))));
    }

    private static Query multiMatch(MultiMatchClause m) {
        if (m.fields() == null || m.fields().isEmpty()) {
            return Query.of(q -> q.matchNone(mn -> mn));
        }
        // ES multi_match 字段权重用 field^boost 语法
        List<String> fields = new ArrayList<>(m.fields().size());
        for (String f : m.fields()) {
            if (m.boosts() != null && m.boosts().get(f) != null) {
                fields.add(f + "^" + m.boosts().get(f));
            } else {
                fields.add(f);
            }
        }
        Operator op = m.operator() == MatchOperator.AND ? Operator.And : Operator.Or;
        // 覆盖 search_analyzer=ik_smart 为 ik_max_word，与 mapping 索引侧切分对齐：
        // 避免"查询切粗粒度词组、索引切细粒度单字"不对称导致 0 命中
        // （典型 case：搜"北京房产"漏掉含"北京"+"房产"的文档；搜"北京 房产"能命中）。
        // 与 {@code matchPhrase} 用 ik_max_word 的逻辑一致。
        return Query.of(q -> q.multiMatch(mm -> mm
                .query(m.text() == null ? "" : m.text())
                .fields(fields)
                .operator(op)
                .analyzer("ik_max_word")));
    }

    private static Query phrase(PhraseClause p) {
        if (p.fields() == null || p.fields().isEmpty()) {
            return Query.of(q -> q.matchNone(mn -> mn));
        }
        if (p.fields().size() == 1) {
            return matchPhrase(p.fields().get(0), p.phrase(), p.slop());
        }
        // 多字段短语：各字段 SHOULD，至少命中一个（对齐 LuceneTranslator bool minShouldMatch=1）
        List<Query> shoulds = new ArrayList<>(p.fields().size());
        for (String f : p.fields()) {
            shoulds.add(matchPhrase(f, p.phrase(), p.slop()));
        }
        return Query.of(q -> q.bool(b -> b.should(shoulds).minimumShouldMatch("1")));
    }

    private static Query matchPhrase(String field, String phrase, int slop) {
        // 覆盖 search_analyzer=ik_smart：用 ik_max_word 切 query 词，与 mapping 的
        // analyzer:ik_max_word 索引侧切分对齐，让 phrase tokens 与 index tokens 位置一致。
        // 不覆盖时 PhraseClause 翻译后 0 命中（用户从文章复制原句无法召回）。
        return Query.of(q -> q.matchPhrase(mp -> mp
                .field(field)
                .query(phrase == null ? "" : phrase)
                .slop(slop)
                .analyzer("ik_max_word")));
    }

    private static Query range(RangeClause r) {
        // ES 8.x 的 RangeQuery 是变体型（term/number/date/untyped）；etime 等字符串范围用 term 变体。
        return Query.of(q -> q.range(rg -> rg.term(t -> {
            t.field(r.field());
            if (r.lower() != null) {
                if (r.includeLower()) {
                    t.gte(r.lower());
                } else {
                    t.gt(r.lower());
                }
            }
            if (r.upper() != null) {
                if (r.includeUpper()) {
                    t.lte(r.upper());
                } else {
                    t.lt(r.upper());
                }
            }
            return t;
        })));
    }

    private static Query bool(BoolClause b) {
        return Query.of(q -> q.bool(bb -> {
            boolean hasMustOrFilter = false;
            int shouldCount = 0;
            for (ClauseEntry entry : b.clauses()) {
                Query sub = translate(entry.clause());
                switch (entry.occur()) {
                    case MUST -> {
                        bb.must(sub);
                        hasMustOrFilter = true;
                    }
                    case FILTER -> {
                        bb.filter(sub);
                        hasMustOrFilter = true;
                    }
                    case SHOULD -> {
                        bb.should(sub);
                        shouldCount++;
                    }
                    case MUST_NOT -> bb.mustNot(sub);
                }
            }
            if (!hasMustOrFilter && shouldCount > 0) {
                bb.minimumShouldMatch(String.valueOf(Math.max(1, b.minimumShouldMatch())));
            } else if (b.minimumShouldMatch() > 0) {
                bb.minimumShouldMatch(String.valueOf(b.minimumShouldMatch()));
            }
            return bb;
        }));
    }

    /**
     * 把一组 filter 子句合并为单个 ES Query：单个直接返回，多个用 bool.filter 组合。
     * 用于混合检索两路共享的过滤条件（对齐 LuceneHybridSearchEngine.buildFilterQuery）。
     */
    static Query combineFilters(List<QueryClause> filters) {
        if (filters == null || filters.isEmpty()) {
            return null;
        }
        if (filters.size() == 1) {
            return translate(filters.get(0));
        }
        List<Query> fs = new ArrayList<>(filters.size());
        for (QueryClause f : filters) {
            fs.add(translate(f));
        }
        return Query.of(q -> q.bool(b -> b.filter(fs)));
    }
}
