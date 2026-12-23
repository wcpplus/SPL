package org.farm2.search.api;

import org.farm2.search.api.request.HybridSearchRequest;
import org.farm2.search.api.response.SearchResponse;

/**
 * 混合检索引擎（RAG 索引实现此接口）：文本 + 向量，RRF 融合。
 * <p>
 * 继承 {@link SearchEngine}，因此混合索引也支持纯文本检索。
 */
public interface HybridSearchEngine extends SearchEngine {

    /**
     * 执行文本 + 向量混合检索，结果以 RRF 融合。
     */
    SearchResponse hybridSearch(HybridSearchRequest request);
}
