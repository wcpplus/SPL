package org.farm2.search.es;

import co.elastic.clients.elasticsearch.core.search.Hit;
import org.farm2.search.api.DocFilter;
import org.farm2.search.api.request.HighlightOptions;
import org.farm2.search.api.response.ResultTag;
import org.farm2.search.api.response.SearchHit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ES 命中结果处理：source 字段快照、高亮覆盖、后置过滤、标签聚合。
 *
 * <p>语义对齐 {@code org.farm2.search.lucene.engine.LuceneHighlighter} / {@code LuceneFields}：
 * <ul>
 *   <li>多值字段在 _source 中已是 {@code List}，单值是 {@code String}，与 LuceneFields.toMap 同形，
 *       因此业务的 {@link DocFilter}（含 toStringList 归一化）可直接复用，无需为 ES 另写过滤逻辑。</li>
 *   <li>高亮：优先用 ES 返回的 highlight 片段（number_of_fragments=1）；无命中片段时回退到原文，
 *       并按 fragmentSize 截断（对齐 Lucene 无命中时 {@code fieldValue.substring(0, fragmentSize-1)}）。</li>
 *   <li>标签聚合：对候选集的显示名字段（tagTitles/typeTitles）按英文/全角逗号拆分计数，
 *       key 字段按下标一一对应；标签名本身可能含顿号/空格，<b>不</b>按顿号/空格拆分。取前 30。</li>
 * </ul>
 */
final class EsResultProcessor {

    static final int TAG_LIMIT = 30;

    private EsResultProcessor() {
    }

    /**
     * 一条命中及其原始 _score（主检索 score 透传为 0f，与 LuceneSearchEngine 一致；
     * 混合检索由调用方覆盖为 RRF 分）。
     */
    static SearchHit toHit(Hit<Map> hit, HighlightOptions hl) {
        Map<String, Object> source = sourceOf(hit);
        Map<String, List<String>> highlight = hit.highlight();
        if (hl != null && hl.enabled() && !hl.fields().isEmpty()) {
            for (String field : hl.fields()) {
                List<String> fragments = (highlight == null) ? null : highlight.get(field);
                if (fragments != null && !fragments.isEmpty()) {
                    source.put(field, fragments.get(0));
                } else {
                    Object raw = source.get(field);
                    if (raw instanceof String s) {
                        source.put(field, truncate(s, hl.fragmentSize()));
                    }
                }
            }
        }
        return new SearchHit(source, 0f);
    }

    /** 混合检索：不做高亮覆盖（RAG 不走 WebSearchService 高亮），直接取 source，score 由调用方设置。 */
    static Map<String, Object> toSource(Hit<Map> hit) {
        return sourceOf(hit);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> sourceOf(Hit<Map> hit) {
        Map<String, Object> source = hit.source();
        if (source == null) {
            // _source 被禁用或缺失（不应发生：我们不做 source 过滤），用 id 兜底
            source = new LinkedHashMap<>();
        }
        // 返回可变 Map，允许调用方 put hybrid_score / 覆盖高亮字段
        return new LinkedHashMap<>(source);
    }

    private static String truncate(String value, int limit) {
        if (limit > 0 && value.length() > limit) {
            return value.substring(0, limit - 1);
        }
        return value;
    }

    /**
     * 标签聚合，逻辑与 {@code LuceneHighlighter.aggregateTags} 一致：
     * 按英文/全角逗号拆分显示名，key 字段按下标配对，按命中数降序取前 {@link #TAG_LIMIT}。
     */
    static List<ResultTag> aggregateTags(List<Map<String, Object>> docs,
                                         String tagField, String keyField) {
        if (tagField == null) {
            return List.of();
        }
        Map<String, ResultTag> dic = new LinkedHashMap<>();
        for (Map<String, Object> doc : docs) {
            Object titles = doc.get(tagField);
            if (titles == null) {
                continue;
            }
            List<String> titleList = splitMulti(titles);
            List<String> keyList = (keyField != null && doc.get(keyField) != null)
                    ? splitMulti(doc.get(keyField)) : List.<String>of();
            for (int i = 0; i < titleList.size(); i++) {
                String t = titleList.get(i);
                if (t.isEmpty()) {
                    continue;
                }
                String k = (i < keyList.size()) ? keyList.get(i) : null;
                ResultTag existing = dic.get(t);
                if (existing != null) {
                    dic.put(t, new ResultTag(existing.title(), existing.key(), existing.knowNum() + 1));
                } else {
                    dic.put(t, new ResultTag(t, k, 1));
                }
            }
        }
        List<ResultTag> tags = new ArrayList<>(dic.values());
        tags.sort((a, b) -> Integer.compare(b.knowNum(), a.knowNum()));
        return tags.size() > TAG_LIMIT ? tags.subList(0, TAG_LIMIT) : tags;
    }

    /**
     * 把多值字段规整为去空白的字符串列表。List 直接取值；字符串只按英文/全角逗号拆分。
     * 标签名可能含顿号/空格（如"mysql、数据备份"是一个标签），不能按它们拆分，否则与 key List 下标错位。
     */
    static List<String> splitMulti(Object value) {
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
