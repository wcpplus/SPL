package org.farm2.search.lucene.engine;

import org.apache.lucene.document.Document;
import org.farm2.search.api.document.IndexDocument;
import org.farm2.search.api.IndexEngine;
import org.farm2.search.api.response.IndexInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * 基于 Lucene 的 {@link IndexEngine} 实现。
 *
 * <p>写入走 {@link LuceneIndexAccess}，分析器用索引分析器（ik_max_word）。
 * upsert 语义通过 updateDocuments(Term("id", id)) 实现：先删同 id 再写。
 */
public class LuceneIndexEngine implements IndexEngine {

    private static final Logger log = LoggerFactory.getLogger(LuceneIndexEngine.class);

    /**
     * 持 holder 而非直接持 access，支持运行时 swap 引用（Lucene 模式 reload）。
     */
    private final LuceneIndexAccessHolder accessHolder;

    public LuceneIndexEngine(LuceneIndexAccessHolder accessHolder) {
        this.accessHolder = accessHolder;
    }

    @Override
    public void createIndex(List<IndexDocument> documents) {
        if (documents == null || documents.isEmpty()) {
            return;
        }
        // 入口取一次 access 引用，避免 reload swap 撕裂（一个 withWrite 周期内所有操作
        // 走同一 access，且不可用时 LuceneIndexAccess.withWrite 内部会抛 IllegalStateException）。
        LuceneIndexAccess access = accessHolder.getCurrent();
        List<Document> luceneDocs = new ArrayList<>(documents.size());
        for (IndexDocument doc : documents) {
            luceneDocs.add(LuceneDocumentMapper.toLucene(doc));
        }
        // 按主键 upsert：逐条 updateDocuments 保证同 id 覆盖；批量场景调用方已分批。
        // IndexWriter.updateDocuments 对整批只接受一个 Term，故逐文档更新。
        access.withWrite(writer -> {
            for (int i = 0; i < documents.size(); i++) {
                writer.updateDocument(
                        new org.apache.lucene.index.Term("id", documents.get(i).id()),
                        luceneDocs.get(i));
            }
        });
    }

    @Override
    public void deleteIndex(List<String> ids, String field) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        accessHolder.getCurrent().deleteByField(field, ids);
    }

    @Override
    public void mergeIndex() {
        accessHolder.getCurrent().forceMerge(1);
    }

    @Override
    public void refresh() {
        accessHolder.getCurrent().refresh();
    }

    @Override
    public void deleteAll() {
        accessHolder.getCurrent().deleteAll();
    }

    @Override
    public IndexInfo info() {
        // 入口取一次 access 引用，避免 reload swap 撕裂
        LuceneIndexAccess access = accessHolder.getCurrent();
        // exists 之前硬编码 true（索引不可用时仍报"已创建"误导用户）；改用 access 实际状态。
        boolean exists = access != null && access.isAvailable();
        return new IndexInfo(exists, access.docCount(), access.sizeBytes(), access.getIndexPath(),
                access.deletedDocs(), access.segmentCount());
    }
}
