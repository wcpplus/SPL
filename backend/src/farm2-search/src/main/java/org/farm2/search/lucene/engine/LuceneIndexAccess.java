package org.farm2.search.lucene.engine;

import jakarta.annotation.PreDestroy;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.SearcherManager;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 单个 Lucene 物理目录的读写入口（NRT）。
 *
 * <p>替换旧实现中"每次操作 new FSDirectory + DirectoryReader/IndexWriter + static 锁"的做法：
 * <ul>
 *   <li>持有单例 {@link FSDirectory}、{@link IndexWriter}、{@link SearcherManager}；</li>
 *   <li>读走 {@link SearcherManager#acquire()}/{@link SearcherManager#release(Object)}，<b>不与写互斥</b>；</li>
 *   <li>写后 {@code commit} + {@code maybeRefresh}，保证 NRT 可见；</li>
 *   <li>仅"删旧+写新/删"这类复合写操作在 {@link #writeLock} 上互斥。</li>
 * </ul>
 *
 * <p>每个物理索引目录（主索引 / RAG 索引）对应一个本类的 Spring 单例。
 * 目录不存在时由 IndexWriter 自动创建空索引，SearcherManager 随之可用。
 */
public class LuceneIndexAccess {

    private static final Logger log = LoggerFactory.getLogger(LuceneIndexAccess.class);

    private final String indexPath;
    private final LuceneAnalyzerProvider analyzerProvider;
    private final ReentrantLock writeLock = new ReentrantLock();

    private Directory directory;
    private IndexWriter writer;
    private SearcherManager searcherManager;

    // 启动期/运行期异常后变 false；false 时写/检索方法抛 IllegalStateException，软失败方法早返回 -1。
    // 设计动机：索引目录打不开时不应阻断 SpringBoot 启动，由上层（LuceneSearchEngineManager +
    // GlobalExceptionHandler）将不可用状态降级为可观测的业务错误。
    private boolean available = false;
    private String failureMessage = null;

    public LuceneIndexAccess(String indexPath, LuceneAnalyzerProvider analyzerProvider) {
        this.indexPath = indexPath;
        this.analyzerProvider = analyzerProvider;
        tryOpen();
    }

    /**
     * 打开索引。失败时按 {@code EsClientHolder.tryReload} 的"启动失败不抛"模式处理：
     * 全抓 {@code Exception}，记 {@code log.warn}（不打堆栈，避免刷屏），把实例标记为不可用。
     * 不阻断 Spring 启动期 {@code @Bean} 装配。
     */
    private void tryOpen() {
        try {
            Path path = Paths.get(indexPath);
            if (!Files.exists(path)) {
                Files.createDirectories(path);
            }
            directory = FSDirectory.open(path);
            IndexWriterConfig config = new IndexWriterConfig(analyzerProvider.getIndexAnalyzer())
                    .setRAMBufferSizeMB(256.0)
                    .setOpenMode(IndexWriterConfig.OpenMode.CREATE_OR_APPEND);
            writer = new IndexWriter(directory, config);
            // writer 已保证存在一个可打开的索引点，SearcherManager 可直接构造
            searcherManager = new SearcherManager(writer, true, true, null);
            available = true;
            log.info("Lucene 索引已打开：{}（docCount={}）", indexPath, writer.getDocStats().numDocs);
        } catch (Exception e) {
            String cause = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
            failureMessage = cause;
            available = false;
            log.warn("Lucene 索引初始化失败（不影响系统启动）：path={}, cause={}", indexPath, cause);
        }
    }

    public boolean isAvailable() {
        return available;
    }

    public String getFailureMessage() {
        return failureMessage;
    }

    /**
     * 入口守卫：索引不可用时抛 {@link IllegalStateException}，由
     * {@code GlobalExceptionHandler} 统一转成 {@code code=0, msg=<本消息>} 业务错误。
     * 仅用于读/写/索引统计方法；"软失败 -1"方法（{@code sizeBytes} 等）走早返回不走这里。
     */
    private void requireAvailable() {
        if (!available) {
            throw new IllegalStateException(
                    "Lucene 索引不可用：path=" + indexPath + ", cause=" + failureMessage);
        }
    }

    public String getIndexPath() {
        return indexPath;
    }

    /** 获取当前 IndexSearcher。用完必须 {@link #release(IndexSearcher)}。 */
    public IndexSearcher acquire() throws IOException {
        requireAvailable();
        return searcherManager.acquire();
    }

    public void release(IndexSearcher searcher) throws IOException {
        // release 不挡 available：哪怕 access 已标记不可用，调用方在途持有的 searcher 仍能 release。
        // 真正的不可用语义由 acquire 入口挡——in-flight 走完 release 后，调用方会从下次 acquire 收到 IllegalStateException。
        searcherManager.release(searcher);
    }

    /**
     * 在写锁内执行写操作，保证"删+写"等复合操作的原子性。
     * 写完自动 commit + maybeRefresh。
     *
     * <p>写入异常时 rollback 会丢弃本批未提交的更改并关闭 writer，随后重新打开一个干净的
     * writer/searcherManager，保证单例在异常后仍可继续服务（否则残留的未提交缓冲会被后续
     * 成功写入误提交）。
     */
    public void withWrite(WriteAction action) {
        requireAvailable();
        writeLock.lock();
        try {
            action.run(writer);
            writer.commit();
            searcherManager.maybeRefresh();
        } catch (IOException | RuntimeException e) {
            try {
                // rollback 会关闭 writer；必须重建，否则后续写入不可用
                writer.rollback();
            } catch (IOException re) {
                log.warn("回滚失败：{}", re.getMessage(), re);
            }
            try {
                reopenAfterError();
            } catch (IOException re) {
                // 重建也失败 → 永久降级为不可用；后续所有写/检索方法抛 IllegalStateException，
                // 软失败方法（sizeBytes 等）早返回 -1。避免反复重试打爆日志。
                log.error("写入失败后重建 writer 失败，索引可能不可用：{}", indexPath, re);
                available = false;
                failureMessage = "写入失败后重建 writer 失败：" + re.getMessage();
            }
            if (e instanceof IOException ioe) {
                throw new RuntimeException("Lucene 写入失败：" + indexPath, ioe);
            }
            throw (RuntimeException) e;
        } finally {
            writeLock.unlock();
        }
    }

    /** rollback 关闭 writer 后，复用同一 Directory 重新打开写入器/搜索管理器。调用方须持有写锁。 */
    private void reopenAfterError() throws IOException {
        try {
            if (searcherManager != null) {
                searcherManager.close();
            }
        } catch (IOException ignored) {
            // 忽略
        }
        // rollback() 已释放写锁但未关闭外部持有的 Directory，直接复用即可
        IndexWriterConfig config = new IndexWriterConfig(analyzerProvider.getIndexAnalyzer())
                .setRAMBufferSizeMB(256.0)
                .setOpenMode(IndexWriterConfig.OpenMode.CREATE_OR_APPEND);
        writer = new IndexWriter(directory, config);
        searcherManager = new SearcherManager(writer, true, true, null);
        log.info("Lucene writer 已在异常后重建：{}", indexPath);
    }

    /** 批量 upsert（按 id）。调用方需把 IndexDocument 转成 Lucene Document。 */
    public void addDocuments(Iterable<? extends org.apache.lucene.document.Document> docs) {
        withWrite(w -> {
            int batch = 0;
            for (org.apache.lucene.document.Document doc : docs) {
                w.addDocument(doc);
                batch++;
                if (batch % 1000 == 0) {
                    w.commit();
                }
            }
        });
    }

    /** 更新文档（按 Term 主键 upsert）。 */
    public void updateDocuments(Term term, Iterable<? extends org.apache.lucene.document.Document> docs) {
        withWrite(w -> w.updateDocuments(term, docs));
    }

    /** 按字段值删除（field=id 时即按主键删除）。 */
    public void deleteByField(String field, List<String> values) {
        withWrite(w -> {
            for (String value : values) {
                w.deleteDocuments(new Term(field, value));
            }
        });
    }

    public void deleteAll() {
        withWrite(w -> w.deleteAll());
    }

    public void forceMerge(int maxSegments) {
        requireAvailable();
        writeLock.lock();
        try {
            writer.forceMerge(maxSegments);
            writer.commit();
            searcherManager.maybeRefresh();
        } catch (IOException e) {
            throw new RuntimeException("forceMerge 失败：" + indexPath, e);
        } finally {
            writeLock.unlock();
        }
    }

    public void refresh() {
        requireAvailable();
        try {
            searcherManager.maybeRefresh();
        } catch (IOException e) {
            throw new RuntimeException("refresh 失败：" + indexPath, e);
        }
    }

    /** 索引文档数（含未刷盘的 NRT 视图）。 */
    public long docCount() {
        // 软失败方法：不可用时早返回 -1（与 sizeBytes/deletedDocs/segmentCount 一致），
        // 保持 IndexInfo 全链路"未知=-1"约定，避免 LuceneIndexEngine.info() 整页挂掉。
        if (!available) return -1;
        IndexSearcher searcher = null;
        try {
            searcher = acquire();
            return searcher.getIndexReader().numDocs();
        } catch (IOException e) {
            throw new RuntimeException("读取 docCount 失败：" + indexPath, e);
        } finally {
            if (searcher != null) {
                try {
                    release(searcher);
                } catch (IOException ignored) {
                    // 忽略释放异常
                }
            }
        }
    }

    /** 索引占用字节数，遍历目录文件求和。 */
    public long sizeBytes() {
        if (!available) return -1;
        try {
            long total = 0;
            for (String file : directory.listAll()) {
                total += directory.fileLength(file);
            }
            return total;
        } catch (IOException e) {
            return -1;
        }
    }

    /**
     * 已标记删除但尚未被段合并回收的文档数。
     *
     * <p>直接读常驻 {@link IndexWriter#getDocStats()}：{@code maxDoc} 含已删除文档，
     * {@code numDocs} 为存活文档，二者之差即待回收的删除数。无需打开 reader。
     */
    public long deletedDocs() {
        if (!available) return -1;
        try {
            IndexWriter.DocStats stats = writer.getDocStats();
            return Math.max(0, stats.maxDoc - stats.numDocs);
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** 当前段数量（reader 的 leaf 数即段数）。 */
    public long segmentCount() {
        if (!available) return -1;
        IndexSearcher searcher = null;
        try {
            searcher = acquire();
            return searcher.getIndexReader().leaves().size();
        } catch (IOException e) {
            return -1;
        } finally {
            if (searcher != null) {
                try {
                    release(searcher);
                } catch (IOException ignored) {
                    // 忽略释放异常
                }
            }
        }
    }

    @PreDestroy
    public void close() {
        try {
            if (searcherManager != null) {
                searcherManager.close();
            }
        } catch (IOException e) {
            log.warn("关闭 SearcherManager 失败：{}", e.getMessage(), e);
        }
        try {
            if (writer != null) {
                writer.close();
            }
        } catch (IOException e) {
            log.warn("关闭 IndexWriter 失败：{}", e.getMessage(), e);
        }
        try {
            if (directory != null) {
                directory.close();
            }
        } catch (IOException e) {
            log.warn("关闭 Directory 失败：{}", e.getMessage(), e);
        }
        log.info("Lucene 索引已关闭：{}", indexPath);
    }

    /** 写操作回调。 */
    @FunctionalInterface
    public interface WriteAction {
        void run(IndexWriter writer) throws IOException;
    }
}
