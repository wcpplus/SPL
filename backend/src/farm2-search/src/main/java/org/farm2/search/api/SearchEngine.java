package org.farm2.search.api;

import org.farm2.search.api.request.SearchRequest;
import org.farm2.search.api.response.SearchResponse;

import java.util.Map;

/**
 * 全文检索引擎（主索引实现此接口）。
 * <p>
 * 实现须线程安全。实例由 {@link SearchEngineManager} 按逻辑索引名提供。
 */
public interface SearchEngine {

    /**
     * 执行检索。
     */
    SearchResponse search(SearchRequest request);

    /**
     * 统计指定字段的各 term 文档数（服务端 terms 聚合），用于仪表盘的类型分布等。
     * <p>要求 {@code field} 在底层为单值精确字段（Lucene StringField / ES keyword），
     * 分词字段会被切碎导致结果无意义。返回 key 为 term 字面值、value 为含该 term 的文档数。
     * <p>默认不支持（如 RAG 向量索引）；需要该能力的引擎重写此方法。
     *
     * @param field 字段名（如 "model"）
     * @return term → 文档数；不保证顺序，由调用方排序
     */
    default Map<String, Long> termCounts(String field) {
        throw new UnsupportedOperationException("当前引擎不支持 termCounts：" + getClass().getName());
    }
}
