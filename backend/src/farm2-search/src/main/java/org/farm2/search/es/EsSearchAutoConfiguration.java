package org.farm2.search.es;

import jakarta.annotation.PreDestroy;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.search.api.SearchEngineManager;
import org.farm2.search.api.VectorDimensionProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Elasticsearch 检索后端的 Spring 装配。
 *
 * <p>仅当 {@code farm2.search.engine=es} 时生效；缺省或设为 {@code lucene} 时由
 * farm2-search 中 Lucene 后端的 {@code LuceneSearchAutoConfiguration} 接管（两者互斥）。
 *
 * <p>连接参数全部走 {@code farm2config.xml}（经 {@link FarmParameterInter}）：
 * <ul>
 *   <li>{@code farm2.config.es.host/port/scheme}：默认 localhost:9200/http（开发简单模式）；</li>
 *   <li>{@code farm2.config.es.username/password}：basic auth，留空则不启用；</li>
 *   <li>{@code farm2.config.es.main.index/rag.index}：物理索引名，默认 skc-main/skc-rag；</li>
 *   <li>{@code farm2.config.es.connect.timeout/socket.timeout}：连接/读超时毫秒；</li>
 *   <li>{@code farm2.config.es.vector.dims}：无 {@link VectorDimensionProvider} bean 时的回退向量维度。</li>
 * </ul>
 *
 * <p><b>客户端热更新</b>：早期实现启动期构造 {@code ElasticsearchClient} 一次并注入到所有
 * 引擎（{@code EsSearchEngine}/{@code EsIndexEngine}），运维改完 ES 配置后必须重启服务才能生效。
 * 现统一改为 {@link EsClientHolder} 持有可热替换的 client 引用：
 * <ul>
 *   <li>本配置类只负责 {@code @Bean} 装配 holder 与三个 manager（不再独立装配 client）；</li>
 *   <li>业务引擎从 {@code holder.getClient()} 取 client（{@code null} 时转 500）；</li>
 *   <li>运维在"索引管理"页点"重新连接"调 {@code holder.reload(params)} 即可切到新 ES 集群；</li>
 *   <li>{@code reload} 失败保留旧 client + availability 标红，避免一次误改把搜索彻底打挂。</li>
 * </ul>
 *
 * <p>组件扫描：{@code AppMain} 的 {@code @ComponentScan(basePackages={"org.farm2","com.farm2"})}
 * 会扫到本包，无需 AutoConfiguration.imports（与 Lucene 后端一致）。
 */
@Configuration
@ConditionalOnProperty(name = "farm2.search.engine", havingValue = "es")
public class EsSearchAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(EsSearchAutoConfiguration.class);

    public static final String PARAM_HOST = "farm2.config.es.host";
    public static final String PARAM_PORT = "farm2.config.es.port";
    public static final String PARAM_SCHEME = "farm2.config.es.scheme";
    public static final String PARAM_USERNAME = "farm2.config.es.username";
    public static final String PARAM_PASSWORD = "farm2.config.es.password";
    public static final String PARAM_MAIN_INDEX = "farm2.config.es.main.index";
    public static final String PARAM_RAG_INDEX = "farm2.config.es.rag.index";
    public static final String PARAM_CONNECT_TIMEOUT = "farm2.config.es.connect.timeout";
    public static final String PARAM_SOCKET_TIMEOUT = "farm2.config.es.socket.timeout";
    public static final String PARAM_VECTOR_DIMS = "farm2.config.es.vector.dims";

    private EsClientHolder holder;

    @Bean
    public EsClientHolder esClientHolder(FarmParameterInter params) {
        log.info("初始化 ES 客户端容器（启动期尝试连接，失败仅 warn）");
        this.holder = new EsClientHolder();
        // 启动期 tryInit：失败不抛（破死锁），availability 标红，业务请求会得到 500
        this.holder.tryInitAtStartup(params);
        return this.holder;
    }

    @Bean
    public SearchEngineManager searchEngineManager(EsClientHolder holder, FarmParameterInter params) {
        String mainIndex = paramOrDefault(params, PARAM_MAIN_INDEX, "skc-main");
        String ragIndex = paramOrDefault(params, PARAM_RAG_INDEX, "skc-rag");
        log.info("初始化 ES SearchEngineManager：main={}，rag={}", mainIndex, ragIndex);
        return new EsSearchEngineManager(holder, mainIndex, ragIndex);
    }

    @Bean
    public EsIndexInitializer esIndexInitializer(EsClientHolder holder, FarmParameterInter params,
                                                 ObjectProvider<VectorDimensionProvider> dimensionProviders) {
        String mainIndex = paramOrDefault(params, PARAM_MAIN_INDEX, "skc-main");
        String ragIndex = paramOrDefault(params, PARAM_RAG_INDEX, "skc-rag");
        int fallbackDims = paramIntOrDefault(params, PARAM_VECTOR_DIMS, 1024);
        return new EsIndexInitializer(holder, mainIndex, ragIndex, dimensionProviders, fallbackDims);
    }

    @PreDestroy
    public void close() {
        if (holder != null) {
            holder.close();
        }
    }

    private static String paramOrDefault(FarmParameterInter params, String key, String def) {
        String v = blankToNull(params.getStringParameter(key));
        return v == null ? def : v;
    }

    private static int paramIntOrDefault(FarmParameterInter params, String key, int def) {
        try {
            String v = blankToNull(params.getStringParameter(key));
            return v == null ? def : Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            log.warn("参数 {} 不是合法整数，使用默认值 {}", key, def);
            return def;
        }
    }

    private static String blankToNull(String v) {
        if (v == null) {
            return null;
        }
        String t = v.trim();
        return t.isEmpty() ? null : t;
    }
}
