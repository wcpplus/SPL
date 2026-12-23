package org.farm2.search.lucene.engine;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.IndexableField;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.highlight.Highlighter;
import org.apache.lucene.search.highlight.InvalidTokenOffsetsException;
import org.apache.lucene.search.highlight.QueryScorer;
import org.apache.lucene.search.highlight.SimpleHTMLFormatter;
import org.apache.lucene.search.highlight.SimpleFragmenter;
import org.apache.lucene.search.highlight.TextFragment;
import org.farm2.search.api.request.HighlightOptions;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lucene 结果字段提取与高亮。
 *
 * <p>逻辑对齐旧 {@code DocumentResult.highlightField}，但：
 * <ul>
 *   <li>切词统一用 {@code indexAnalyzer}（ik_max_word）——与索引写入侧切词粒度对齐，
 *       避免高亮 token 集合与索引 term 集合不对称（典型 case：搜"北京房产"漏高亮、
 *       搜"房产北京"能高亮）。调用方（{@code LuceneSearchEngine}）从
 *       {@code LuceneAnalyzerProvider.getIndexAnalyzer()} 注入。</li>
 *   <li>title/text 字段先做 HTML 转义（而非二次剥离）：stored text 入库时已剥离过 HTML，
 *       其中的字面示例代码（如 {@code <div} 片段）再剥离会被当标签吞掉内容，转义则原样展示且不可执行；</li>
 *   <li>高亮标签默认 {@code <span class='lucene_index'>}，与旧实现一致。</li>
 * </ul>
 */
final class LuceneHighlighter {

    private LuceneHighlighter() {
    }

    /** 把一个 Lucene Document 转为字段 Map，并对指定字段做高亮。 */
    static Map<String, Object> toFields(Document doc, HighlightOptions options,
                                        Query luceneQuery, Analyzer contentAnalyzer) {
        Map<String, Object> node = new LinkedHashMap<>();
        // 按字段名去重遍历：多值 KEYWORD（tagKeys/typeIds）在 Document 中是同名字段数组，
        // doc.get(name) 只返回第一个值，必须用 getValues 收集为 List，否则结构化过滤字段会丢值。
        Map<String, Integer> seen = new LinkedHashMap<>();
        for (IndexableField field : doc.getFields()) {
            seen.putIfAbsent(field.name(), 1);
        }
        for (String name : seen.keySet()) {
            String[] values = doc.getValues(name);
            if (values == null || values.length == 0) {
                continue;
            }
            if (values.length == 1) {
                String rawValue = values[0];
                if (options != null && options.enabled() && options.fields().contains(name)) {
                    node.put(name, highlight(name, rawValue, options, luceneQuery, contentAnalyzer));
                } else {
                    node.put(name, rawValue);
                }
            } else {
                List<String> list = new ArrayList<>(values.length);
                for (String v : values) {
                    list.add(v);
                }
                node.put(name, list);
            }
        }
        return node;
    }

    private static String highlight(String field, String fieldValue, HighlightOptions options,
                                    Query luceneQuery, Analyzer contentAnalyzer) {
        try {
            if (field.equals("title") || field.equals("text")) {
                // 转义而非剥离：stored text 在索引写入侧已做过一次 HTML 剥离，本身是纯文本，
                // 但可能含有字面的示例代码（如配置指南里的 <div id="app" 片段）。
                // 这里若再次 getTextByHtml 剥离，jsoup 会把字面 <div 当真实标签——
                // 未闭合时会吞掉它到下一个 > 之间的全部内容（含命中关键词），
                // 导致摘要只显示开头、无高亮（实测案例：搜"如下属性"命中文本第 99 字符却无法高亮）。
                // 转义后标签以文本原样展示、不可执行，高亮 span 在转义后插入不受影响；
                // 前端 v-html 侧另有 sanitizeHtml 做第二道防线。
                fieldValue = escapeHtml(fieldValue);
            }
            QueryScorer scorer;
            if (options.queryTerms() == null || options.queryTerms().isEmpty()) {
                scorer = new QueryScorer(luceneQuery, field);
            } else {
                scorer = new QueryScorer(buildTermQuery(field, options.queryTerms(), contentAnalyzer), field);
            }
            SimpleHTMLFormatter formatter =
                    new SimpleHTMLFormatter(options.preTag(), options.postTag());
            Highlighter highlighter = new Highlighter(formatter, scorer);
            highlighter.setTextFragmenter(new SimpleFragmenter(Math.max(1, options.fragmentSize())));
            TokenStream tokenStream = contentAnalyzer.tokenStream(field, fieldValue);
            TextFragment[] fragments =
                    highlighter.getBestTextFragments(tokenStream, fieldValue, false, 1);
            if (fragments != null && fragments.length > 0 && fragments[0] != null
                    && fragments[0].getScore() > 0) {
                return fragments[0].toString();
            }
            int limit = options.fragmentSize();
            if (limit > 0 && fieldValue.length() > limit) {
                return fieldValue.substring(0, limit - 1);
            }
            return fieldValue;
        } catch (IOException | InvalidTokenOffsetsException e) {
            return fieldValue;
        }
    }

    /**
     * HTML 转义：把 &lt; &gt; &amp; 转为实体，使标签以文本形式展示且不可执行。
     * 文本节点场景转义这三个字符足够（引号只有在属性值内才需要转义）。
     */
    private static String escapeHtml(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static org.apache.lucene.search.Query buildTermQuery(String field, List<String> words,
                                                                 Analyzer contentAnalyzer) throws IOException {
        org.apache.lucene.search.BooleanQuery.Builder builder =
                new org.apache.lucene.search.BooleanQuery.Builder();
        for (String keyword : words) {
            try (TokenStream ts = contentAnalyzer.tokenStream(field, new java.io.StringReader(keyword))) {
                CharTermAttribute termAttr = ts.addAttribute(CharTermAttribute.class);
                ts.reset();
                while (ts.incrementToken()) {
                    builder.add(new org.apache.lucene.search.TermQuery(
                            new org.apache.lucene.index.Term(field, termAttr.toString())),
                            org.apache.lucene.search.BooleanClause.Occur.SHOULD);
                }
                ts.end();
            }
        }
        return builder.build();
    }

    /**
     * 标签聚合：对候选文档的显示名字段（tagTitles/typeTitles）按逗号/顿号/空格拆分计数，
     * 取前 limit 个。当提供了 keyField（tagKeys/typeIds）时，按下标与显示名一一对应，
     * 填充 {@link org.farm2.search.api.response.ResultTag#key()}，供前端结构化下钻。
     */
    static List<org.farm2.search.api.response.ResultTag> aggregateTags(List<Map<String, Object>> docs,
                                                                       String tagField,
                                                                       String keyField,
                                                                       int limit) {
        if (tagField == null) {
            return List.of();
        }
        Map<String, org.farm2.search.api.response.ResultTag> dic = new LinkedHashMap<>();
        for (Map<String, Object> doc : docs) {
            Object titles = doc.get(tagField);
            if (titles == null) {
                continue;
            }
            List<String> titleList = splitMulti(titles);
            // key 字段：多值 KEYWORD 时是 List<String>，与 title 按下标对应；单值也兼容
            List<String> keyList = (keyField != null && doc.get(keyField) != null)
                    ? splitMulti(doc.get(keyField)) : List.<String>of();
            for (int i = 0; i < titleList.size(); i++) {
                String t = titleList.get(i);
                if (t.isEmpty()) {
                    continue;
                }
                String k = (i < keyList.size()) ? keyList.get(i) : null;
                org.farm2.search.api.response.ResultTag existing = dic.get(t);
                if (existing != null) {
                    dic.put(t, new org.farm2.search.api.response.ResultTag(
                            existing.title(), existing.key(), existing.knowNum() + 1));
                } else {
                    dic.put(t, new org.farm2.search.api.response.ResultTag(t, k, 1));
                }
            }
        }
        List<org.farm2.search.api.response.ResultTag> tags = new ArrayList<>(dic.values());
        tags.sort((a, b) -> Integer.compare(b.knowNum(), a.knowNum()));
        if (tags.size() > limit) {
            return tags.subList(0, limit);
        }
        return tags;
    }

    /**
     * 把多值字段规整为去空白的字符串列表。
     * List 直接取值；字符串只按英文/全角逗号拆分——写入端（KnowIndexDocument#setTag 等）
     * 统一用英文逗号 join，标签名本身可能含顿号/空格（如"mysql、数据备份"是一个标签），
     * 不能按顿号/空格拆，否则与不拆分的 key List 下标错位。
     */
    private static List<String> splitMulti(Object value) {
        List<String> raw = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object o : list) {
                if (o != null) {
                    raw.add(o.toString());
                }
            }
        } else {
            for (String s : value.toString().replace("，", ",").split(",")) {
                raw.add(s);
            }
        }
        List<String> out = new ArrayList<>(raw.size());
        for (String s : raw) {
            if (s != null) {
                String t = s.trim();
                if (!t.isEmpty()) {
                    out.add(t);
                }
            }
        }
        return out;
    }
}
