package org.farm2.search.es;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.indices.ExistsRequest;
import org.farm2.search.api.SearchEngineManager;
import org.farm2.search.api.VectorDimensionProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 启动时确保 main/rag 两个 ES 索引存在：不存在则用 classpath 下的 mapping 模板创建。
 *
 * <p><b>启动容错</b>：早期实现启动期抛 {@code RuntimeException}，ES 不可用时把整个 skc
 * 启动链路打断（运维死锁：登录页都进不去 → 改不了 ES 配置 → 永远启不来）。现由
 * {@link EsClientHolder#tryInitAtStartup} 内部 try-catch，<b>本类的 run 只在
 * client 可用时执行 ensureIndex</b>，client 不可用时静默跳过，业务方后续在第一次
 * 访问索引时再懒 ensure。
 *
 * <p>已存在的索引<b>不</b>重建、不更新 mapping（字段类型/分词器变更需人工重建，与 Lucene
 * "改字段需重建索引"一致）。
 *
 * <p>向量维度来源（rag）：
 * <ol>
 *   <li>优先取容器中唯一的 {@link VectorDimensionProvider} bean（由 farm2-ai 实现，
 *       查询 {@code AIFLOW_CHUNK_INFO.EMBSIZE} 的最大值），解决"检索模块不能反向依赖 ai-flow"；</li>
 *   <li>无 bean 或返回非正值时，回退参数 {@code farm2.config.es.vector.dims}（默认 1024）。</li>
 * </ol>
 *
 * <p>维度在建索引时固定，换嵌入模型导致维度变化时必须先删除 rag 索引再重启（或走全量重建）。
 */
public class EsIndexInitializer implements ApplicationRunner, EsClientHolder.IndexEnsurer {

    private static final Logger log = LoggerFactory.getLogger(EsIndexInitializer.class);

    private static final String MAIN_MAPPING = "/es-mapping/skc-main.json";
    private static final String RAG_MAPPING = "/es-mapping/skc-rag.json";
    private static final String DIMS_PLACEHOLDER = "__VECTOR_DIMS__";

    private final EsClientHolder holder;
    private final String mainIndex;
    private final String ragIndex;
    private final ObjectProvider<VectorDimensionProvider> dimensionProviders;
    private final int fallbackDims;

    public EsIndexInitializer(EsClientHolder holder,
                              String mainIndex, String ragIndex,
                              ObjectProvider<VectorDimensionProvider> dimensionProviders,
                              int fallbackDims) {
        this.holder = holder;
        this.mainIndex = mainIndex;
        this.ragIndex = ragIndex;
        this.dimensionProviders = dimensionProviders;
        this.fallbackDims = fallbackDims;
    }

    @Override
    public void run(ApplicationArguments args) {
        // 把本类注册为 holder 的索引 ensurer，让业务方在 client 切换后能触发懒 ensure。
        holder.registerIndexEnsurer(this);
        // 启动期：ES 不可用也不抛（破死锁）。索引 ensure 在 client 可用时执行一次。
        if (holder.getClient() == null) {
            log.warn("ES 启动期不可用，跳过索引 ensure；业务方将在首次访问时懒初始化（main={}，rag={}）",
                    mainIndex, ragIndex);
            return;
        }
        ensureIndexSafely(mainIndex, readResource(MAIN_MAPPING));
        ensureIndexSafely(ragIndex, buildRagMapping());
    }

    /**
     * {@link EsClientHolder.IndexEnsurer} 实现：holder 转发来的 ensure 请求。
     * 未托管的索引名返回 false（不假装成功）——业务层会得到 500 + 明确错误，
     * 比"以为就绪但实际 ES 没这个 index"更易定位。当前业务仅传 mainIndex/ragIndex
     * 两种托管索引名，但作为 IndexEnsurer 契约应严格判定。
     */
    @Override
    public boolean ensure(String indexName) {
        if (indexName.equals(mainIndex)) {
            return ensureIndexSafely(indexName, readResource(MAIN_MAPPING));
        }
        if (indexName.equals(ragIndex)) {
            return ensureIndexSafely(indexName, buildRagMapping());
        }
        log.warn("EsIndexInitializer 不托管索引：{}（main={}，rag={}）",
                indexName, mainIndex, ragIndex);
        return false;
    }

    private String buildRagMapping() {
        int dims = resolveDims();
        String template = readResource(RAG_MAPPING);
        return template.replace(DIMS_PLACEHOLDER, String.valueOf(dims));
    }

    private int resolveDims() {
        VectorDimensionProvider provider = dimensionProviders.getIfAvailable();
        if (provider != null) {
            try {
                int dims = provider.getVectorDimension(SearchEngineManager.INDEX_RAG);
                if (dims > 0) {
                    log.info("RAG 向量维度来自 VectorDimensionProvider：{}", dims);
                    return dims;
                }
            } catch (Exception e) {
                log.warn("从 VectorDimensionProvider 读取向量维度失败，回退参数默认值 {}", fallbackDims, e);
            }
        }
        log.info("RAG 向量维度使用回退值：{}（farm2.config.es.vector.dims）", fallbackDims);
        return fallbackDims;
    }

    /**
     * 索引 ensure：失败只 warn 不抛（与启动容错保持一致）。返回是否成功。
     * 已存在的索引不重建、不更新 mapping。
     */
    private boolean ensureIndexSafely(String name, String mappingJson) {
        ElasticsearchClient client = holder.getClient();
        if (client == null) {
            return false;
        }
        try {
            boolean exists = client.indices().exists(ExistsRequest.of(e -> e.index(name))).value();
            if (exists) {
                log.info("ES 索引已存在，跳过创建：{}", name);
                return true;
            }
            try (InputStream in = new ByteArrayInputStream(mappingJson.getBytes(StandardCharsets.UTF_8))) {
                // withJson 直接吃 settings+mappings 模板，避免用 Builder 逐字段拼装
                client.indices().create(c -> c.index(name).withJson(in));
                log.info("ES 索引已创建：{}", name);
                return true;
            }
        } catch (Exception e) {
            log.warn("ensureIndex 失败：{} - {}", name, e.getMessage());
            return false;
        }
    }

    private String readResource(String classpath) {
        try (InputStream in = EsIndexInitializer.class.getResourceAsStream(classpath)) {
            if (in == null) {
                throw new IllegalStateException("找不到 mapping 资源：" + classpath);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("读取 mapping 资源失败：" + classpath, e);
        }
    }
}
