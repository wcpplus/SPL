package org.farm2.search.api.request;

import java.util.List;

/**
 * 高亮选项。默认 pre/role tag 保持与旧实现一致：{@code <span class='lucene_index'>}。
 *
 * @param enabled       是否开启高亮
 * @param fields        需要高亮的字段（空表示不高亮）
 * @param fragmentSize  摘要长度（字符数）
 * @param preTag        高亮前缀
 * @param postTag       高亮后缀
 * @param queryTerms    用于高亮的关键词（Lucene Highlighter 需要；ES 可从 query 推导）
 */
public record HighlightOptions(boolean enabled,
                               List<String> fields,
                               int fragmentSize,
                               String preTag,
                               String postTag,
                               List<String> queryTerms) {

    public static final String DEFAULT_PRE_TAG = "<span class='lucene_index'>";
    public static final String DEFAULT_POST_TAG = "</span>";

    public static HighlightOptions none() {
        return new HighlightOptions(false, List.of(), 0, DEFAULT_PRE_TAG, DEFAULT_POST_TAG, List.of());
    }

    public static HighlightOptions of(List<String> fields, int fragmentSize, List<String> queryTerms) {
        return new HighlightOptions(true, fields, fragmentSize, DEFAULT_PRE_TAG, DEFAULT_POST_TAG, queryTerms);
    }
}
