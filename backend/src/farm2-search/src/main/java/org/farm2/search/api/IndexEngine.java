package org.farm2.search.api;

import org.farm2.search.api.document.IndexDocument;
import org.farm2.search.api.response.IndexInfo;

import java.util.List;

/**
 * 索引写入引擎。
 * <p>
 * 实现须线程安全。写入后是否立即可读由实现保证（Lucene NRT 实现会在写后 maybeRefresh）。
 */
public interface IndexEngine {

    /** 批量新增/更新文档（以 doc.id 为主键，upsert 语义）。 */
    void createIndex(List<IndexDocument> documents);

    /** 按文档主键 id 删除（等价 {@code deleteIndex(ids, "id")}）。 */
    default void deleteIndex(List<String> ids) {
        deleteIndex(ids, "id");
    }

    /**
     * 按指定字段值删除（field 可为 id/knowId/questionId/appId/model 等）。
     * 注意按非主键字段删除通常是 delete-by-query，成本高于按 id 删除。
     */
    void deleteIndex(List<String> ids, String field);

    /** 强制段合并（Lucene forceMerge / ES forcemerge），用于重建后优化。 */
    void mergeIndex();

    /** 刷新，使写入对检索可见（Lucene openIfChanged/maybeRefresh / ES refresh）。 */
    void refresh();

    /** 删除全部文档（清空索引，用于全量重建前清理；Lucene 删除目录，ES deleteByQuery matchAll 或 delete index）。 */
    void deleteAll();

    /** 索引信息。 */
    IndexInfo info();

    /**
     * 进入批量装载模式：全量重建开始前调用，实现可临时降低刷新频率以提升吞吐。
     * <p>ES 实现会把 {@code refresh_interval} 置为 -1 并让期间的 bulk 写入使用 {@code refresh=false}，
     * 避免每批都阻塞等待一次 refresh（默认 1s）；Lucene 本地写入足够快，默认空实现。
     * <p>必须与 {@link #endBulkLoad()} 成对出现（建议 try/finally）。在线增量写<b>不要</b>调用此方法，
     * 否则写入不会立即可见。
     */
    default void beginBulkLoad() {
    }

    /**
     * 退出批量装载模式：恢复刷新设置并强制 refresh，使批量写入可见（全量重建完成后调用）。
     */
    default void endBulkLoad() {
    }
}
