package org.farm2.search.es;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.Refresh;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.CountResponse;
import co.elastic.clients.elasticsearch.indices.IndicesStatsResponse;
import co.elastic.clients.elasticsearch.core.bulk.BulkOperation;
import co.elastic.clients.elasticsearch.core.bulk.BulkResponseItem;
import co.elastic.clients.elasticsearch.core.bulk.IndexOperation;
import co.elastic.clients.elasticsearch.indices.RefreshResponse;
import org.farm2.search.api.IndexEngine;
import org.farm2.search.api.document.IndexDocument;
import org.farm2.search.api.response.IndexInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 基于 ES 的 {@link IndexEngine} 实现。
 *
 * <p>对齐 {@code org.farm2.search.lucene.engine.LuceneIndexEngine}：
 * <ul>
 *   <li>upsert：bulk {@code index} 操作，{@code _id} = {@link IndexDocument#id()}，同 id 覆盖
 *       （语义等同 Lucene {@code updateDocument(Term("id",id), doc)}）；写入后 refresh=wait_for，
 *       保证写后立即可读（对齐 Lucene NRT commit+maybeRefresh）。</li>
 *   <li>删除：field=id 用 bulk delete by id；其它字段用 delete_by_query（terms 精确匹配）。</li>
 *   <li>{@link #mergeIndex()} → forcemerge maxSegments=1；{@link #refresh()} → index refresh。</li>
 *   <li>{@link #deleteAll()} → delete_by_query match_all（保留 mapping，对齐 Lucene deleteAll 不清目录）。</li>
 * </ul>
 */
public class EsIndexEngine implements IndexEngine {

    private static final Logger log = LoggerFactory.getLogger(EsIndexEngine.class);

    private final EsClientHolder holder;
    private final String indexName;

    /**
     * 批量装载模式开关。为 true 时 bulk 写入用 {@code refresh=false}（不阻塞等待 refresh），
     * 由 {@link #beginBulkLoad()}/{@link #endBulkLoad()} 在全量重建期间开关。
     * 在线增量写保持 false，继续用 wait_for 保证写后读一致。
     */
    private volatile boolean bulkLoad = false;
    /** 进入批量模式前的原始 refresh_interval，结束时恢复（ES 默认为 "1s"）。 */
    private volatile String savedRefreshInterval;
    /** 进入批量模式前的原始副本数，结束时恢复（单节点通常为 "0"）。 */
    private volatile String savedNumberOfReplicas;

    public EsIndexEngine(EsClientHolder holder, String indexName) {
        this.holder = holder;
        this.indexName = indexName;
    }

    /** 取 client：null 时抛 {@link EsUnavailableException}（→ 500）。 */
    private co.elastic.clients.elasticsearch.ElasticsearchClient clientOrThrow() {
        co.elastic.clients.elasticsearch.ElasticsearchClient c = holder.getClient();
        if (c == null) {
            throw new EsUnavailableException("ES 客户端不可用，请先在索引管理页点击“重新连接”");
        }
        return c;
    }

    /**
     * 取 client 并确保本引擎使用的索引已 ensure（懒初始化）。
     * 任一失败抛 {@link EsUnavailableException} → 500。
     */
    private co.elastic.clients.elasticsearch.ElasticsearchClient requireReady() {
        co.elastic.clients.elasticsearch.ElasticsearchClient c = clientOrThrow();
        if (!holder.ensureIndex(indexName)) {
            throw new EsUnavailableException("ES 索引未就绪：" + indexName);
        }
        return c;
    }

    @Override
    public void createIndex(List<IndexDocument> documents) {
        if (documents == null || documents.isEmpty()) {
            return;
        }
        co.elastic.clients.elasticsearch.ElasticsearchClient client = requireReady();
        List<BulkOperation> ops = new ArrayList<>(documents.size());
        for (IndexDocument doc : documents) {
            Map<String, Object> source = EsDocumentMapper.toSource(doc);
            ops.add(BulkOperation.of(b -> b.index(
                    IndexOperation.of(i -> i.index(indexName).id(doc.id()).document(source)))));
        }
        BulkRequest req = BulkRequest.of(b -> b
                .operations(ops)
                // 在线写用 wait_for 保证写后读一致（对齐 Lucene NRT）；批量重建时用 false 不等待，
                // 由 endBulkLoad 统一刷新，避免每批（~10 条）都阻塞约 1s 拖慢全量重建。
                .refresh(bulkLoad ? Refresh.False : Refresh.WaitFor));
        try {
            BulkResponse resp = client.bulk(req);
            if (resp.errors()) {
                StringBuilder sb = new StringBuilder();
                for (BulkResponseItem item : resp.items()) {
                    if (item.error() != null) {
                        sb.append('[').append(item.id()).append("] ").append(item.error().reason()).append("; ");
                    }
                }
                throw new RuntimeException("ES 批量写入存在失败项：" + sb);
            }
        } catch (IOException e) {
            throw new RuntimeException("ES 批量写入失败：" + indexName, e);
        }
    }

    @Override
    public void deleteIndex(List<String> ids, String field) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        co.elastic.clients.elasticsearch.ElasticsearchClient client = requireReady();
        try {
            if (field == null || "id".equals(field)) {
                // 按主键：bulk delete by _id
                List<BulkOperation> ops = new ArrayList<>(ids.size());
                for (String id : ids) {
                    final String fid = id;
                    ops.add(BulkOperation.of(b -> b.delete(d -> d.index(indexName).id(fid))));
                }
                BulkResponse resp = client.bulk(BulkRequest.of(b -> b
                        .operations(ops)
                        .refresh(bulkLoad ? Refresh.False : Refresh.WaitFor)));
                if (resp.errors()) {
                    throw new RuntimeException("ES 批量删除存在失败项：" + firstError(resp));
                }
            } else {
                // 非主键字段：delete_by_query terms（对齐 Lucene deleteDocuments(new Term(field,value))）
                List<co.elastic.clients.elasticsearch._types.FieldValue> values = new ArrayList<>(ids.size());
                for (String id : ids) {
                    values.add(co.elastic.clients.elasticsearch._types.FieldValue.of(id));
                }
                final List<co.elastic.clients.elasticsearch._types.FieldValue> fvs = values;
                Query query = Query.of(q -> q.terms(t -> t.field(field).terms(tv -> tv.value(fvs))));
                client.deleteByQuery(d -> d.index(indexName).query(query).refresh(true));
            }
        } catch (IOException e) {
            throw new RuntimeException("ES 删除失败：" + indexName + " field=" + field, e);
        }
    }

    @Override
    public void mergeIndex() {
        co.elastic.clients.elasticsearch.ElasticsearchClient client = clientOrThrow();
        try {
            client.indices().forcemerge(f -> f.index(indexName).maxNumSegments(1L));
            client.indices().refresh(r -> r.index(indexName));
        } catch (IOException e) {
            throw new RuntimeException("ES forcemerge 失败：" + indexName, e);
        }
    }

    @Override
    public void refresh() {
        co.elastic.clients.elasticsearch.ElasticsearchClient client = requireReady();
        try {
            RefreshResponse resp = client.indices().refresh(r -> r.index(indexName));
            log.debug("ES refresh 完成：{}，分片失败数={}", indexName, resp.shards().failed());
        } catch (IOException e) {
            throw new RuntimeException("ES refresh 失败：" + indexName, e);
        }
    }

    /**
     * 进入批量装载模式：临时把 {@code refresh_interval} 置为 -1（关闭自动刷新）、
     * 副本数置 0，并让后续 bulk 写入不再每批 wait_for refresh。
     *
     * <p>这是全量重建慢的主要优化点：默认每页 10 条、每批 wait_for refresh（约 1s），
     * 3337 条会被切成数百批并累计等待数百秒；关闭后写入只做追加，最后统一 refresh+forcemerge。
     * settings 读取/修改失败时只告警，不影响 {@link #bulkLoad} 标志带来的 bulk 提速。
     */
    @Override
    public void beginBulkLoad() {
        // 先标志位：即使下面 settings 调整失败，bulk 也会用 refresh=false，这是最大收益项。
        bulkLoad = true;
        co.elastic.clients.elasticsearch.ElasticsearchClient client;
        try {
            client = clientOrThrow();
        } catch (EsUnavailableException e) {
            log.warn("ES 不可用，跳过 beginBulkLoad settings 调整：{}", e.getMessage());
            return;
        }
        try {
            // 读取原始设置以便恢复（显式设置在 settings()，未设置项在 defaults()）。
            savedRefreshInterval = "1s";
            savedNumberOfReplicas = "0";
            try {
                var resp = client.indices().getSettings(g -> g.index(indexName).includeDefaults(true));
                var idx = resp.get(indexName);
                if (idx != null) {
                    if (idx.settings() != null && idx.settings().refreshInterval() != null) {
                        savedRefreshInterval = idx.settings().refreshInterval().time();
                    } else if (idx.defaults() != null && idx.defaults().refreshInterval() != null) {
                        savedRefreshInterval = idx.defaults().refreshInterval().time();
                    }
                    if (idx.settings() != null && idx.settings().numberOfReplicas() != null) {
                        savedNumberOfReplicas = idx.settings().numberOfReplicas();
                    }
                }
            } catch (Exception readErr) {
                log.warn("读取 ES 原始 settings 失败，按默认值恢复：{}", indexName, readErr);
            }
            final String ri = savedRefreshInterval;
            final String nr = savedNumberOfReplicas;
            client.indices().putSettings(s -> s.index(indexName).settings(st -> st
                    .numberOfReplicas("0")
                    .refreshInterval(t -> t.time("-1"))));
            log.info("ES 进入批量装载模式：{}（原 refresh_interval={}, replicas={}）", indexName, ri, nr);
        } catch (IOException e) {
            log.warn("ES 设置批量装载参数失败，仍以 refresh=false 写入：{}", indexName, e);
        }
    }

    /**
     * 退出批量装载模式：恢复 refresh_interval 与副本数，强制 refresh 使数据可见，
     * 再 forcemerge 合并段（同时优化 HNSW 向量图）。即使恢复失败，也会先把 bulkLoad 关掉
     * 并刷新，保证数据可见。
     */
    @Override
    public void endBulkLoad() {
        bulkLoad = false;
        co.elastic.clients.elasticsearch.ElasticsearchClient client;
        try {
            client = clientOrThrow();
        } catch (EsUnavailableException e) {
            log.warn("ES 不可用，跳过 endBulkLoad settings 恢复：{}", e.getMessage());
            return;
        }
        try {
            final String ri = savedRefreshInterval != null ? savedRefreshInterval : "1s";
            final String nr = savedNumberOfReplicas != null ? savedNumberOfReplicas : "0";
            client.indices().putSettings(s -> s.index(indexName).settings(st -> st
                    .numberOfReplicas(nr)
                    .refreshInterval(t -> t.time(ri))));
            client.indices().refresh(r -> r.index(indexName));
            log.info("ES 退出批量装载模式，已恢复 settings 并 refresh：{}（refresh_interval={}, replicas={}）",
                    indexName, ri, nr);
        } catch (Exception e) {
            log.warn("ES 恢复 settings 失败：{}，请手动检查 refresh_interval/number_of_replicas", indexName, e);
        }
        try {
            client.indices().forcemerge(f -> f.index(indexName).maxNumSegments(1L));
        } catch (IOException e) {
            log.warn("ES forcemerge 失败（不影响数据可见性）：{}", indexName, e);
        }
    }

    @Override
    public void deleteAll() {
        co.elastic.clients.elasticsearch.ElasticsearchClient client = requireReady();
        try {
            // 保留索引与 mapping，只清文档（对齐 Lucene IndexWriter.deleteAll 不清目录结构）
            client.deleteByQuery(d -> d.index(indexName)
                    .query(q -> q.matchAll(m -> m))
                    .refresh(true));
        } catch (IOException e) {
            throw new RuntimeException("ES deleteAll 失败：" + indexName, e);
        }
    }

    @Override
    public IndexInfo info() {
        co.elastic.clients.elasticsearch.ElasticsearchClient client = holder.getClient();
        if (client == null) {
            // ES 不可用：info 退化为"索引不存在"语义（不抛异常，避免拖垮 /info 整页）
            return new IndexInfo(false, 0, -1, indexName, -1, -1);
        }
        try {
            boolean exists = client.indices().exists(e -> e.index(indexName)).value();
            if (!exists) {
                return new IndexInfo(false, 0, -1, indexName, -1, -1);
            }
            // count 失败不应拖垮整页：docCount 退 -1（未知），其余指标尽力填充。
            long docCount = -1;
            try {
                docCount = client.count(c -> c.index(indexName)).count();
            } catch (Exception countErr) {
                log.warn("读取 ES 文档数失败：{}", indexName, countErr);
            }
            long sizeBytes = -1;
            long deletedDocs = -1;
            long segmentCount = -1;
            try {
                IndicesStatsResponse stats = client.indices().stats(s -> s.index(indexName));
                var pri = stats.indices().get(indexName);
                if (pri != null && pri.total() != null) {
                    var total = pri.total();
                    if (total.store() != null) {
                        sizeBytes = total.store().sizeInBytes();
                    }
                    // DocsStats.deleted() 返回包装类型 Long，可能为 null，拆箱前先判空。
                    if (total.docs() != null && total.docs().deleted() != null) {
                        deletedDocs = total.docs().deleted();
                    }
                    if (total.segments() != null) {
                        segmentCount = total.segments().count();
                    }
                }
            } catch (Exception statErr) {
                // 含 IOException（传输层）与 ElasticsearchException（401/5xx 等错误响应，RuntimeException）。
                log.warn("读取 ES 索引统计失败：{}", indexName, statErr);
            }
            return new IndexInfo(true, docCount, sizeBytes, indexName, deletedDocs, segmentCount);
        } catch (Exception e) {
            // 与 SearchEngineManager.engineInfo 同样的容错承诺：索引读取失败时降级返回未知，
            // 而不是抛异常拖垮整个 /info（ElasticsearchException 是 RuntimeException，必须抓 Exception）。
            log.warn("读取 ES 索引信息失败：{}", indexName, e);
            return new IndexInfo(false, 0, -1, indexName, -1, -1);
        }
    }

    private String firstError(BulkResponse resp) {
        for (BulkResponseItem item : resp.items()) {
            if (item.error() != null) {
                return "[" + item.id() + "] " + item.error().reason();
            }
        }
        return "unknown";
    }
}
