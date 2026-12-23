package org.farm2.search.lucene.engine;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Lucene 索引 access 的 holder，支持运行时原子 swap 引用。
 *
 * <p>照搬 {@code EsClientHolder} 模式：engine 不直接持 {@link LuceneIndexAccess}（含 writer、
 * searcherManager、directory 这些生命周期重资源），而是通过本 holder 间接访问；
 * reload 时先建新 access 替换 holder 内的引用，旧 access 在 in-flight 操作完成后关闭，
 * 避免 swap 引用瞬间"切断"在途请求。
 *
 * <p>并发模型：{@link #getCurrent()} 无锁 O(1)；{@link #swap(LuceneIndexAccess)}
 * 由外部 manager 锁串行化（{@code LuceneSearchEngineManager.luceneReload}），
 * 本类内部不做同步。
 *
 * <p>关键约束：engine 内部应在方法入口调一次 {@code getCurrent()} 存到局部变量，
 * 后续用局部变量，避免 swap 撕裂导致 in-flight 操作的多次访问拿到不同实例。
 */
public class LuceneIndexAccessHolder {

    private static final Logger log = LoggerFactory.getLogger(LuceneIndexAccessHolder.class);

    private final String name;          // 逻辑索引名（main / rag）
    private final AtomicReference<LuceneIndexAccess> ref = new AtomicReference<>();

    public LuceneIndexAccessHolder(String name, LuceneIndexAccess initial) {
        this.name = name;
        this.ref.set(initial);
    }

    public String getName() {
        return name;
    }

    /** 获取当前 access。无锁。 */
    public LuceneIndexAccess getCurrent() {
        return ref.get();
    }

    /**
     * 原子替换当前 access。返回旧 access（调用方负责关闭）。
     * 调用方必须持有外部锁（manager 级）以避免与并发 reload 冲突。
     */
    public LuceneIndexAccess swap(LuceneIndexAccess newOne) {
        return ref.getAndSet(newOne);
    }

    /** 当前 access 是否可用。不可用包括：access 为 null、或 tryOpen 失败、或运行时降级。 */
    public boolean isAvailable() {
        LuceneIndexAccess cur = ref.get();
        return cur != null && cur.isAvailable();
    }

    /**
     * Spring 容器关闭时委托给当前 access 的关闭逻辑。
     * 这里不调用旧 access 的 close——reload 已 swap 出去的旧 access 由
     * {@code LuceneSearchEngineManager} 在 swap 后调用；本方法只处理容器关闭时
     * 仍持有在 holder 里的"最后一份" access。
     */
    @PreDestroy
    public void close() {
        LuceneIndexAccess cur = ref.get();
        if (cur != null) {
            try {
                cur.close();
            } catch (Exception e) {
                log.warn("关闭 Lucene 索引失败：name={}, cause={}", name, e.getMessage());
            }
        }
    }
}
