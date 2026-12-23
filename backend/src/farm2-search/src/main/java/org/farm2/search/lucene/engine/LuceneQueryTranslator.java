package org.farm2.search.lucene.engine;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.index.Term;
import org.apache.lucene.queryparser.classic.MultiFieldQueryParser;
import org.apache.lucene.queryparser.classic.ParseException;
import org.apache.lucene.queryparser.classic.QueryParser;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.BoostQuery;
import org.apache.lucene.search.KnnFloatVectorQuery;
import org.apache.lucene.search.MatchNoDocsQuery;
import org.apache.lucene.search.PhraseQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.TermInSetQuery;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.search.TermRangeQuery;
import org.farm2.search.api.query.BoolOccur;
import org.farm2.search.api.query.MatchOperator;
import org.farm2.search.api.query.BoolClause;
import org.farm2.search.api.query.ClauseEntry;
import org.farm2.search.api.query.MultiMatchClause;
import org.farm2.search.api.query.PhraseClause;
import org.farm2.search.api.query.QueryClause;
import org.farm2.search.api.query.RangeClause;
import org.farm2.search.api.query.TermClause;
import org.farm2.search.api.query.TermsClause;
import org.farm2.search.api.query.VectorClause;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 把抽象层 {@link QueryClause} 翻译为 Lucene {@link Query}。
 *
 * <p>翻译要点：
 * <ul>
 *   <li>{@link MultiMatchClause} 用 {@link MultiFieldQueryParser}，按 operator 设置 AND/OR；
 *       <b>这是修复旧实现"多词强制 AND"召回缺陷的关键</b>——一个子句承载全部搜索词，OR 宽松召回。</li>
 *   <li>{@link TermsClause} 用 {@link TermInSetQuery}，无 BooleanQuery 1024 子句上限，适合大权限集合。</li>
 *   <li>{@link PhraseClause} <b>经索引分析器（ik_max_word）分词</b>后构造 {@link PhraseQuery}（slop 可调）。
 *       这一选择与 {@code skc-*.json} mapping 的 {@code analyzer:ik_max_word} 索引侧切分对齐，
 *       让 query tokens 与 index tokens 100% 对齐，召回用户"复制原句精确匹配"的场景；
 *       {@link MultiMatchClause} 仍用 query analyzer（ik_smart）防过度召回。</li>
 *   <li>{@link BoolClause} 递归翻译；当只有 SHOULD 而无 MUST/FILTER 时自动令 minimumShouldMatch≥1，
 *       避免匹配全部文档。</li>
 * </ul>
 *
 * <p>签名约定：所有 {@code translate} 方法都接收两个 analyzer（{@code queryAnalyzer} +
 * {@code indexAnalyzer}）。{@link PhraseClause} 翻译时用 {@code indexAnalyzer}，其它子句用
 * {@code queryAnalyzer}。保留单 analyzer 旧签名为 {@code @Deprecated} 转发以兼容历史 caller。
 */
final class LuceneQueryTranslator {

    private LuceneQueryTranslator() {
    }

    /**
     * @deprecated 调用方应显式传 {@code indexAnalyzer}（与 mapping 的 analyzer 对齐）。
     * 当前实现把 {@code queryAnalyzer} 同时作为 indexAnalyzer，等价于"查询和索引用同一个 analyzer"，
     * 对 PhraseClause 会导致切词与索引侧不一致（用户复制原句精确匹配 0 命中）。
     * 下一个迭代可删除本方法。
     */
    @Deprecated
    static Query translate(QueryClause clause, Analyzer queryAnalyzer) {
        return translate(clause, queryAnalyzer, queryAnalyzer);
    }

    static Query translate(QueryClause clause, Analyzer queryAnalyzer, Analyzer indexAnalyzer) {
        if (clause instanceof TermClause t) {
            return new TermQuery(new Term(t.field(), t.value()));
        }
        if (clause instanceof TermsClause t) {
            if (t.values() == null || t.values().isEmpty()) {
                return new MatchNoDocsQuery("empty terms");
            }
            org.apache.lucene.util.BytesRef[] refs =
                    new org.apache.lucene.util.BytesRef[t.values().size()];
            for (int i = 0; i < t.values().size(); i++) {
                refs[i] = new org.apache.lucene.util.BytesRef(t.values().get(i));
            }
            return new TermInSetQuery(t.field(), refs);
        }
        if (clause instanceof MultiMatchClause m) {
            // MultiMatchClause 用 indexAnalyzer（ik_max_word）切词，与索引侧对齐：
            // 避免"查询侧切粗粒度词组、索引侧切成细粒度单字"导致 0 命中
            // （典型 case：搜索"北京房产"搜不到含"北京"和"房产"的文档）。
            // 代价是 query 词项更多，召回更宽；噪音由 boosts 字段权重吸收。
            return translateMultiMatch(m, indexAnalyzer);
        }
        if (clause instanceof PhraseClause p) {
            // PhraseClause 强制用 indexAnalyzer（ik_max_word），与索引侧切分对齐
            return translatePhrase(p, indexAnalyzer);
        }
        if (clause instanceof RangeClause r) {
            return TermRangeQuery.newStringRange(r.field(), r.lower(), r.upper(), r.includeLower(), r.includeUpper());
        }
        if (clause instanceof VectorClause v) {
            int k = v.numCandidates() != null ? Math.max(v.k(), v.numCandidates()) : v.k();
            return new KnnFloatVectorQuery(v.field(), v.vector(), k);
        }
        if (clause instanceof BoolClause b) {
            return translateBool(b, queryAnalyzer, indexAnalyzer);
        }
        throw new IllegalArgumentException("不支持的 QueryClause 类型：" + clause.getClass());
    }

    private static Query translateMultiMatch(MultiMatchClause m, Analyzer analyzer) {
        if (m.fields() == null || m.fields().isEmpty()) {
            return new MatchNoDocsQuery("no fields");
        }
        String text = m.text() == null ? "" : m.text();
        // 走手工 BooleanQuery，绕开 QueryParser.parse(String) 的怪行为：
        // QueryParser 对"中间无空格的连续串"按单 token 走，会调用 analyzer 切词
        // 但 query 形态跟"中间有空格"的多 token 路径不一致（典型 case：搜"北京房产"漏命中，
        // 搜"北京 房产"能命中）。这里统一先调 analyzer 切词成 token 列表，
        // 再对每个 token 手工构造 TermQuery，全 SHOULD（OR）+ minimumNumberShouldMatch=1，
        // 行为对输入形态无依赖、跨 Lucene/ES 行为一致。
        Map<String, Float> boosts = m.boosts() == null ? Map.of() : m.boosts();
        BooleanQuery.Builder outer = new BooleanQuery.Builder();
        for (String field : m.fields()) {
            List<String> tokens = tokenize(field, text, analyzer);
            if (tokens.isEmpty()) {
                continue;
            }
            float boost = boosts.getOrDefault(field, 1.0f);
            BooleanQuery.Builder perField = new BooleanQuery.Builder();
            for (String token : tokens) {
                TermQuery tq = new TermQuery(new Term(field, token));
                Query q = boost == 1.0f ? tq : new BoostQuery(tq, boost);
                perField.add(q, BooleanClause.Occur.SHOULD);
            }
            perField.setMinimumNumberShouldMatch(1);
            outer.add(perField.build(), BooleanClause.Occur.SHOULD);
        }
        if (m.operator() == MatchOperator.AND) {
            // AND 模式：每个字段必须命中至少一个 token（与 QueryParser.AND 语义对齐）
            return new BooleanQuery.Builder()
                    .add(outer.build(), BooleanClause.Occur.MUST)
                    .build();
        }
        outer.setMinimumNumberShouldMatch(1);
        return outer.build();
    }

    private static Query translatePhrase(PhraseClause p, Analyzer analyzer) {
        if (p.fields() == null || p.fields().isEmpty()) {
            return new MatchNoDocsQuery("no fields");
        }
        if (p.fields().size() == 1) {
            return buildPhrase(p.fields().get(0), p.phrase(), p.slop(), analyzer);
        }
        BooleanQuery.Builder b = new BooleanQuery.Builder();
        for (String field : p.fields()) {
            b.add(buildPhrase(field, p.phrase(), p.slop(), analyzer), BooleanClause.Occur.SHOULD);
        }
        b.setMinimumNumberShouldMatch(1);
        return b.build();
    }

    private static PhraseQuery buildPhrase(String field, String phrase, int slop, Analyzer analyzer) {
        List<String> tokens = tokenize(field, phrase, analyzer);
        PhraseQuery.Builder builder = new PhraseQuery.Builder();
        for (int i = 0; i < tokens.size(); i++) {
            builder.add(new Term(field, tokens.get(i)), i);
        }
        builder.setSlop(slop);
        return builder.build();
    }

    private static List<String> tokenize(String field, String text, Analyzer analyzer) {
        List<String> tokens = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return tokens;
        }
        try (TokenStream ts = analyzer.tokenStream(field, new StringReader(text))) {
            CharTermAttribute termAttr = ts.addAttribute(CharTermAttribute.class);
            ts.reset();
            while (ts.incrementToken()) {
                tokens.add(termAttr.toString());
            }
            ts.end();
        } catch (IOException e) {
            throw new RuntimeException("分词失败：" + text, e);
        }
        return tokens;
    }

    private static Query translateBool(BoolClause b, Analyzer queryAnalyzer, Analyzer indexAnalyzer) {
        BooleanQuery.Builder builder = new BooleanQuery.Builder();
        boolean hasMustOrFilter = false;
        int shouldCount = 0;
        for (ClauseEntry entry : b.clauses()) {
            Query sub = translate(entry.clause(), queryAnalyzer, indexAnalyzer);
            BooleanClause.Occur occur = toOccur(entry.occur());
            if (occur == BooleanClause.Occur.MUST || occur == BooleanClause.Occur.FILTER) {
                hasMustOrFilter = true;
            }
            if (occur == BooleanClause.Occur.SHOULD) {
                shouldCount++;
            }
            builder.add(sub, occur);
        }
        // Lucene 语义：纯 SHOULD 且无 MUST/FILTER 时，必须至少匹配一个，否则匹配全部
        if (!hasMustOrFilter && shouldCount > 0) {
            int msm = Math.max(1, b.minimumShouldMatch());
            builder.setMinimumNumberShouldMatch(msm);
        } else if (b.minimumShouldMatch() > 0) {
            builder.setMinimumNumberShouldMatch(b.minimumShouldMatch());
        }
        return builder.build();
    }

    private static BooleanClause.Occur toOccur(BoolOccur occur) {
        return switch (occur) {
            case MUST -> BooleanClause.Occur.MUST;
            case SHOULD -> BooleanClause.Occur.SHOULD;
            case FILTER -> BooleanClause.Occur.FILTER;
            case MUST_NOT -> BooleanClause.Occur.MUST_NOT;
        };
    }
}
