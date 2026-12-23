package org.farm2.search.lucene.engine;

import org.apache.lucene.util.Version;
import org.farm2.search.api.HybridSearchEngine;
import org.farm2.search.api.IndexEngine;
import org.farm2.search.api.SearchEngine;
import org.farm2.search.api.SearchEngineManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Lucene 后端的 {@link SearchEngineManager}：按逻辑索引名（main/rag）路由。
 *
 * <p>main 与 rag 是两个物理目录，各自持有独立的 {@link LuceneIndexAccess}、
 * {@link SearchEngine}、{@link HybridSearchEngine}、{@link IndexEngine} 单例。
 * rag 支持混合检索；main 仅支持全文检索。
 *
 * <p><b>降级语义（不可阻断启动）</b>：{@link LuceneIndexAccess#tryOpen} 失败时
 * 仅记 warn 日志并把 access 标记为不可用，不抛 RuntimeException；本 manager 仍正常
 * 把 access（不可用）包装成 holder 注册到 map，业务层通过
 * {@link #engineInfo()}.health="RED" / 接口返回 {@code code=0} 知晓。
 *
 * <p><b>运行时热重载</b>：照搬 {@code EsClientHolder} holder 模式 —
 * engine 持 {@link LuceneIndexAccessHolder} 而非 {@link LuceneIndexAccess}，
 * 调用方通过 {@link LuceneIndexAccessHolder#getCurrent()} 间接拿当前 access。
 * {@link #luceneReload(Function)} 在 manager 级同步锁内原子 swap holder 引用，
 * in-flight 操作持旧 access 引用走完不被打断。
 */
public class LuceneSearchEngineManager implements SearchEngineManager {

    private static final Logger log = LoggerFactory.getLogger(LuceneSearchEngineManager.class);

    /**
     * 逻辑索引名 → access holder。holder 内部用 AtomicReference 持当前 access，
     * reload 时原子切换。
     */
    private final Map<String, LuceneIndexAccessHolder> accessHolders = new ConcurrentHashMap<>();
    private final Map<String, SearchEngine> searchEngines = new ConcurrentHashMap<>();
    private final Map<String, HybridSearchEngine> hybridEngines = new ConcurrentHashMap<>();
    private final Map<String, IndexEngine> indexEngines = new ConcurrentHashMap<>();

    /** reload 时需要复用同一 analyzerProvider 创建新 access。 */
    private final LuceneAnalyzerProvider analyzerProvider;

    public LuceneSearchEngineManager(LuceneAnalyzerProvider analyzerProvider,
                                     String mainIndexPath, String ragIndexPath) {
        this.analyzerProvider = analyzerProvider;
        register(INDEX_MAIN, mainIndexPath, false);
        register(INDEX_RAG, ragIndexPath, true);
    }

    /**
     * 注册一个逻辑索引。
     *
     * <p>索引初始化失败（{@link LuceneIndexAccess#isAvailable()} = false）时，
     * access 仍注册到 holder，engine 也正常构造；调用方通过
     * {@link #engineInfo()} health="RED" 知晓。
     */
    private void register(String name, String path, boolean hybrid) {
        LuceneIndexAccess access = new LuceneIndexAccess(path, analyzerProvider);
        LuceneIndexAccessHolder holder = new LuceneIndexAccessHolder(name, access);
        accessHolders.put(name, holder);
        if (hybrid) {
            LuceneHybridSearchEngine h = new LuceneHybridSearchEngine(holder, analyzerProvider);
            hybridEngines.put(name, h);
            searchEngines.put(name, h);
        } else {
            searchEngines.put(name, new LuceneSearchEngine(holder, analyzerProvider));
        }
        indexEngines.put(name, new LuceneIndexEngine(holder));
    }

    @Override
    public SearchEngine getSearchEngine(String index) {
        SearchEngine engine = searchEngines.get(index);
        if (engine == null) {
            throw new IllegalArgumentException("未注册的逻辑索引：" + index);
        }
        return engine;
    }

    @Override
    public HybridSearchEngine getHybridSearchEngine(String index) {
        HybridSearchEngine engine = hybridEngines.get(index);
        if (engine == null) {
            throw new UnsupportedOperationException("逻辑索引不支持混合检索：" + index);
        }
        return engine;
    }

    @Override
    public IndexEngine getIndexEngine(String index) {
        IndexEngine engine = indexEngines.get(index);
        if (engine == null) {
            throw new IllegalArgumentException("未注册的逻辑索引：" + index);
        }
        return engine;
    }

    /**
     * 引擎元信息。任一逻辑索引（main/rag）不可用 → health=RED，让前端"索引状态"页
     * 立即显示"异常"+红色；这是与 ES 模式"集群健康"的语义对齐 —— 把"索引能不能用"
     * 这种底层健康度通过同一个 health 字段传达。
     */
    @Override
    public EngineInfo engineInfo() {
        boolean allAvailable = accessHolders.values().stream()
                .allMatch(LuceneIndexAccessHolder::isAvailable);
        String health = allAvailable ? "GREEN" : "RED";
        return new EngineInfo("Lucene", Version.LATEST.toString(), health);
    }

    /**
     * 根据最新参数表重建 Lucene 索引 access。供控制台"重新加载索引目录"按钮调用。
     *
     * <p>并发安全：{@code synchronized (this)} 串行化所有 reload；reload 本身罕见，
     * 无收益并发。
     *
     * <p>对每个逻辑索引（main / rag）：
     * <ol>
     *   <li>若新路径 == 旧路径（holder 当前 access 的路径）→ <b>跳过</b>：不重建不 swap，
     *       避免"换路径到同位置必撞 write.lock"的边界（旧 access 还活着，{@code FSDirectory.open}
     *       同一目录会立即报错 Lock held by this virtual machine）；</li>
     *   <li>用最新参数建新 {@link LuceneIndexAccess}（{@code tryOpen} 失败仅记日志，不抛）；
     *       不可用 → 关闭新实例，保留旧 holder，<b>回滚</b>任何已 swap 的 access（swap 回去 + 关新建），返回 UNAVAILABLE；</li>
     *   <li>可用 → {@code holder.swap(newAccess)} 原子切引用，<b>不立即关旧 access</b>：
     *       此时旧 access 还可能持有 in-flight 的 searcher.release() / 写入 commit —
     *       必须等所有 index 都 swap 成功才能批量关旧；中途失败则回滚已 swap 的（swap 回去 + 关新建）。</li>
     * </ol>
     *
     * <p>最终成功后，批量关所有旧 access（让 in-flight 写操作的 commit/rollback 走完）。
     * 任一 index 失败：回滚所有已 swap 的 holder 到旧 access（业务零感知），返回 UNAVAILABLE。
     *
     * @param paramReader 参数 key → 字符串值；返回 null 表示该参数未设置
     * @return reload 结果；AVAILABLE=两个新路径都打开成功；UNAVAILABLE=任一失败（保留旧 access）
     */
    public SearchEngineManager.EsBackendStatus luceneReload(Function<String, String> paramReader) {
        synchronized (this) {
            Function<String, String> reader = paramReader != null ? paramReader : k -> null;
            // 已 swap 但旧 access 尚未 close 的 holder 列表。final 后批量 close。
            Map<String, LuceneIndexAccess> swappedOldAccesses = new LinkedHashMap<>();
            // 已 swap 进 holder 的新 access 列表。失败时需要 swap 回去并 close。
            Map<String, LuceneIndexAccess> swappedNewAccesses = new LinkedHashMap<>();
            String mainPath = null;
            String ragPath = null;
            try {
                for (String name : List.of(INDEX_MAIN, INDEX_RAG)) {
                    String key = INDEX_MAIN.equals(name)
                            ? LuceneSearchAutoConfiguration.PARAM_INDEX_DIR
                            : LuceneSearchAutoConfiguration.PARAM_RAG_DIR;
                    String newPath = reader.apply(key);
                    if (newPath == null || newPath.isBlank()) {
                        return rollbackAndUnavail(swappedOldAccesses, swappedNewAccesses,
                                "参数 " + key + " 未配置或为空");
                    }
                    LuceneIndexAccessHolder holder = accessHolders.get(name);
                    if (holder == null) {
                        return rollbackAndUnavail(swappedOldAccesses, swappedNewAccesses,
                                "逻辑索引未注册：" + name);
                    }
                    // 同目录跳过：避免无谓重建 + 同目录锁冲突（写 lock 还在旧 access 手里）
                    LuceneIndexAccess current = holder.getCurrent();
                    if (current != null && newPath.equals(current.getIndexPath())) {
                        log.info("reload skip：name={} 路径未变（{}）", name, newPath);
                        if (name.equals(INDEX_MAIN)) {
                            mainPath = newPath;
                        } else {
                            ragPath = newPath;
                        }
                        continue;
                    }
                    LuceneIndexAccess newAccess = new LuceneIndexAccess(newPath, analyzerProvider);
                    if (!newAccess.isAvailable()) {
                        String msg = "新路径打开失败：path=" + newPath
                                + ", cause=" + newAccess.getFailureMessage();
                        try { newAccess.close(); } catch (Exception ignored) { }
                        return rollbackAndUnavail(swappedOldAccesses, swappedNewAccesses, msg);
                    }
                    // swap 引用：旧 access 暂不关（让 in-flight 写完）
                    LuceneIndexAccess oldAccess = holder.swap(newAccess);
                    swappedOldAccesses.put(name, oldAccess);
                    swappedNewAccesses.put(name, newAccess);
                    if (name.equals(INDEX_MAIN)) {
                        mainPath = newPath;
                    } else {
                        ragPath = newPath;
                    }
                }
                // 全部成功：批量关旧 access（此时已无 in-flight，因为已 commit/rollback）
                for (Map.Entry<String, LuceneIndexAccess> e : swappedOldAccesses.entrySet()) {
                    try {
                        e.getValue().close();
                    } catch (Exception ex) {
                        log.warn("关闭旧 Lucene 索引失败：name={}, cause={}", e.getKey(), ex.getMessage());
                    }
                }
                log.info("Lucene 索引重新加载完成：main={}, rag={}", mainPath, ragPath);
                return SearchEngineManager.EsBackendStatus.available(mainPath);
            } catch (RuntimeException e) {
                // 极端异常：保证不抛到 controller；回滚后返回 UNAVAILABLE 让前端展示。
                return rollbackAndUnavail(swappedOldAccesses, swappedNewAccesses,
                        "reload 异常：" + e.getMessage());
            }
        }
    }

    /**
     * 回滚已 swap 的 holder：把每个 name 的新 access swap 回旧 access，并 close 新 access。
     * 用于"任一 index 失败"或"极端异常"路径，保证业务层始终看到一致的旧 access。
     */
    private SearchEngineManager.EsBackendStatus rollbackAndUnavail(
            Map<String, LuceneIndexAccess> swappedOldAccesses,
            Map<String, LuceneIndexAccess> swappedNewAccesses,
            String message) {
        // 按 swap 顺序倒序回滚（后 swap 的先回滚，让 holder 恢复到最后 swap 前的状态）
        List<String> names = new ArrayList<>(swappedNewAccesses.keySet());
        for (int i = names.size() - 1; i >= 0; i--) {
            String name = names.get(i);
            LuceneIndexAccessHolder holder = accessHolders.get(name);
            LuceneIndexAccess newAccess = swappedNewAccesses.get(name);
            LuceneIndexAccess oldAccess = swappedOldAccesses.get(name);
            if (holder == null || newAccess == null || oldAccess == null) {
                continue;
            }
            LuceneIndexAccess currentInHolder = holder.swap(oldAccess);
            // currentInHolder 应当就是 newAccess（刚 swap 进去的），关掉它
            if (currentInHolder == newAccess) {
                try { newAccess.close(); } catch (Exception ignored) { }
            } else {
                // 异常：holder 当前不是预期的新 access；保守地关闭新 access
                log.warn("reload 回滚异常：name={}, holder 当前 access 与预期不一致", name);
                try { newAccess.close(); } catch (Exception ignored) { }
            }
        }
        return SearchEngineManager.EsBackendStatus.unavailable(message);
    }
}
