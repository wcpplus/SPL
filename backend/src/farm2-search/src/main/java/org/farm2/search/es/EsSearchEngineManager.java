package org.farm2.search.es;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.search.api.HybridSearchEngine;
import org.farm2.search.api.IndexEngine;
import org.farm2.search.api.SearchEngine;
import org.farm2.search.api.SearchEngineManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * ES 后端的 {@link SearchEngineManager}：按逻辑索引名（main/rag）路由到物理 ES index。
 *
 * <p>main 仅全文检索；rag 支持文本 + 向量混合检索。两者共享同一个 {@link EsClientHolder}，
 * 但各自持有独立的 {@link EsSearchEngine}/{@link EsHybridSearchEngine}/{@link EsIndexEngine}
 * 与物理索引名（{@code skc-main}/{@code skc-rag}）。
 *
 * <p>与 {@code org.farm2.search.lucene.engine.LuceneSearchEngineManager} 行为对齐：
 * main 取 hybrid 引擎抛 {@link UnsupportedOperationException}。
 *
 * <p>对外暴露 {@link #esAvailability()} / {@link #esReload(Function)}：把 ES 内部
 * {@link Availability} 转译为 API 层的 {@link EsBackendStatus}，让业务层（WebLuceneController）
 * 不必直接 import {@code org.farm2.search.es}。参数读取走 {@link FarmParameterInter}，
 * 通过 {@code paramReader} 适配器注入，避免本接口污染 API 层。
 */
public class EsSearchEngineManager implements SearchEngineManager {

    private static final Logger log = LoggerFactory.getLogger(EsSearchEngineManager.class);

    private final EsClientHolder holder;
    private final Map<String, SearchEngine> searchEngines = new ConcurrentHashMap<>();
    private final Map<String, HybridSearchEngine> hybridEngines = new ConcurrentHashMap<>();
    private final Map<String, IndexEngine> indexEngines = new ConcurrentHashMap<>();

    public EsSearchEngineManager(EsClientHolder holder, String mainIndex, String ragIndex) {
        this.holder = holder;
        register(INDEX_MAIN, mainIndex, false);
        register(INDEX_RAG, ragIndex, true);
    }

    private void register(String logical, String physical, boolean hybrid) {
        if (hybrid) {
            EsHybridSearchEngine h = new EsHybridSearchEngine(holder, physical);
            hybridEngines.put(logical, h);
            // rag 同时支持纯文本检索（HybridSearchEngine extends SearchEngine）
            searchEngines.put(logical, h);
        } else {
            searchEngines.put(logical, new EsSearchEngine(holder, physical));
        }
        indexEngines.put(logical, new EsIndexEngine(holder, physical));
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

    @Override
    public EngineInfo engineInfo() {
        // 版本与集群健康任一读取失败都不应拖垮仪表盘：版本失败退 null，健康失败退 UNKNOWN。
        // 注意 ES 客户端把传输异常包成 IOException，但把 401/403/5xx 等错误响应包成
        // ElasticsearchException（RuntimeException），故这里必须 catch Exception，不能只抓 IOException。
        ElasticsearchClient client = holder.getClient();
        if (client == null) {
            // 客户端不可用：返回 UNAVAILABLE（区别于集群 RED/UNKNOWN），让前端能区分"连不上"和"集群挂了"
            return new EngineInfo("Elasticsearch", null, "UNAVAILABLE");
        }
        String version = null;
        String health = "UNKNOWN";
        try {
            version = client.info().version().number();
        } catch (Exception e) {
            log.warn("读取 ES 版本失败", e);
        }
        try {
            var status = client.cluster().health(h -> h).status();
            // HealthStatus 枚举名为 Green/Yellow/Red，统一转大写以契合契约 GREEN/YELLOW/RED。
            health = status != null ? status.name().toUpperCase() : "UNKNOWN";
        } catch (Exception e) {
            log.warn("读取 ES 集群健康失败", e);
        }
        return new EngineInfo("Elasticsearch", version, health);
    }

    @Override
    public EsBackendStatus esAvailability() {
        // holder.getAvailability() 永远不抛（AtomicReference 读快照），直接把 Status 字段映射过去。
        // AVAILABLE/UNAVAILABLE/UNKNOWN → AVAILABLE/UNAVAILABLE/UNAVAILABLE（UNKNOWN 在前端
        // 等同不可用，避免误判为"已就绪"）。
        Availability av = holder.getAvailability();
        return switch (av.status()) {
            case AVAILABLE -> EsBackendStatus.available(av.target());
            case UNAVAILABLE -> EsBackendStatus.unavailable(av.message());
            case UNKNOWN -> EsBackendStatus.unavailable("ES 状态未知（启动期未完成初始化）");
        };
    }

    @Override
    public EsBackendStatus esReload(Function<String, String> paramReader) {
        // API 层不允许传 null（业务层不会犯，但兜底）；null 时用空 reader 让 holder 走默认值
        // —— 与启动期行为一致。
        Function<String, String> reader = paramReader != null ? paramReader : key -> null;
        Availability av = holder.reload(new ParamReaderAdapter(reader));
        return switch (av.status()) {
            case AVAILABLE -> EsBackendStatus.available(av.target());
            case UNAVAILABLE -> EsBackendStatus.unavailable(av.message());
            case UNKNOWN -> EsBackendStatus.unavailable("ES 状态未知（启动期未完成初始化）");
        };
    }

    /**
     * 把 API 层传入的 {@code Function<String, String>} 适配成 {@link FarmParameterInter}。
     *
     * <p>{@link EsClientHolder} 在 reload 流程中只会调用 {@link #getStringParameter}，其它方法
     * 均为兜底：抛 {@link UnsupportedOperationException}。如果未来 EsClientHolder 增加对其它
     * 参数类型（如 int/bool）的读取，本适配器需要同步补齐——目前不需要。
     */
    private static final class ParamReaderAdapter implements FarmParameterInter {
        private final Function<String, String> reader;

        ParamReaderAdapter(Function<String, String> reader) {
            this.reader = reader;
        }

        @Override
        public String getStringParameter(String key) {
            return reader.apply(key);
        }

        @Override
        public void initXmlToDatabase() {
            throw new UnsupportedOperationException("ParamReaderAdapter 不支持 initXmlToDatabase");
        }

        @Override
        public java.util.List<org.farm2.base.parameter.ParameterGroupDomain> getGroups() {
            throw new UnsupportedOperationException("ParamReaderAdapter 不支持 getGroups");
        }

        @Override
        public int getIntParameter(String key) {
            throw new UnsupportedOperationException("ParamReaderAdapter 不支持 getIntParameter");
        }

        @Override
        public java.util.List<String> getStringListParameter(String key) {
            throw new UnsupportedOperationException("ParamReaderAdapter 不支持 getStringListParameter");
        }

        @Override
        public Long getLongParameter(String key) {
            throw new UnsupportedOperationException("ParamReaderAdapter 不支持 getLongParameter");
        }

        @Override
        public boolean getBooleanParameter(String key) {
            throw new UnsupportedOperationException("ParamReaderAdapter 不支持 getBooleanParameter");
        }

        @Override
        public Object getObjectParameter(String key) {
            throw new UnsupportedOperationException("ParamReaderAdapter 不支持 getObjectParameter");
        }

        @Override
        public String getParameterScope(String key) {
            throw new UnsupportedOperationException("ParamReaderAdapter 不支持 getParameterScope");
        }

        @Override
        public java.util.List<String> getParameterKeysByScope(String scope) {
            throw new UnsupportedOperationException("ParamReaderAdapter 不支持 getParameterKeysByScope");
        }

        @Override
        public java.util.List<java.util.Map<String, String>> getParameterOptions(String key) {
            throw new UnsupportedOperationException("ParamReaderAdapter 不支持 getParameterOptions");
        }
    }
}
