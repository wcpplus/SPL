package org.farm2.search.es;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import org.elasticsearch.client.RestClient;
import org.farm2.base.parameter.FarmParameterInter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicReference;

/**
 * ES 客户端可热替换的容器。
 *
 * <p><b>设计动机</b>：早期 ES 客户端在 {@code EsSearchAutoConfiguration} 启动时构造一次，
 * 绑死 host/port/账密。后台参数管理页（{@code /system/parameter}）改了
 * {@code farm2.config.es.*}，参数层（{@code FarmCaches}）已自动失效，<b>但客户端实例不变</b>，
 * 必须显式 reload。本类提供：
 * <ul>
 *   <li>{@link #getClient()}：业务调用方每次拿当前 client，O(1) 无锁；</li>
 *   <li>{@link #reload(FarmParameterInter)}：根据最新参数重建客户端；</li>
 *   <li>{@link #getAvailability()}：给前端展示当前连接状态；</li>
 *   <li>{@link #tryInitAtStartup(FarmParameterInter)}：启动期尝试一次，<b>失败不抛</b>，避免
 *       ES 不可用时 skc 启动失败（破死锁）；</li>
 *   <li>{@link #close()}：Spring 容器关闭时释放旧连接。</li>
 * </ul>
 *
 * <p><b>reload 失败处理</b>：用新 client 试连，失败时关闭新 client、<b>保留旧 client</b>，
 * availability 标红。原 client 仍可服务，避免一次误改配置把搜索彻底打挂。
 *
 * <p><b>并发</b>：{@code restRef} / {@code clientRef} / {@code optsRef} 用
 * {@link AtomicReference}，读路径完全无锁；{@code tryReload} 用 {@code synchronized}
 * 串行化切换过程（同一进程内 reload 罕见，并发无收益）。
 *
 * <p><b>与索引初始化的协作</b>：本类只管 client 切换，索引 ensure 仍由
 * {@code EsIndexInitializer} 负责；本类提供 {@link #markIndexEnsured(String)} /
 * {@link #needsEnsure(String)} 给索引初始化器在切换 client 时同步重置。
 */
public class EsClientHolder {

    private static final Logger log = LoggerFactory.getLogger(EsClientHolder.class);

    private final AtomicReference<RestClient> restRef = new AtomicReference<>();
    private final AtomicReference<ElasticsearchClient> clientRef = new AtomicReference<>();
    private final AtomicReference<EsClientFactory.Options> optsRef = new AtomicReference<>();
    private final AtomicReference<Availability> availabilityRef =
            new AtomicReference<>(Availability.unknown());
    /** 索引已 ensure 过的标记，reload 时清空（旧 client 服务的索引不能信任） */
    private final java.util.Set<String> ensuredIndexes =
            java.util.concurrent.ConcurrentHashMap.newKeySet();
    /**
     * 索引 ensure 委托：业务方调 {@link #ensureIndex(String)} 时实际干活的对象，
     * 由 {@code EsIndexInitializer} 启动期注入。注入前调用 {@code ensureIndex} 是 noop。
     */
    private volatile IndexEnsurer indexEnsurer = name -> false;

    /**
     * 返回当前 client；reload 中或从未成功时返回 null。
     * 调用方必须在拿到 null 时降级为"ES 不可用"语义（业务返回 500）。
     */
    public ElasticsearchClient getClient() {
        return clientRef.get();
    }

    /** 当前可用性快照。 */
    public Availability getAvailability() {
        return availabilityRef.get();
    }

    /**
     * 启动期调用：尝试按当前参数建 client；<b>任何失败都只 log，不抛</b>，确保
     * ES 不可用时 skc 服务仍能启动。
     */
    public void tryInitAtStartup(FarmParameterInter params) {
        tryReload(params);
    }

    /**
     * 根据最新参数重建客户端。
     *
     * <p>流程：读参数 → 与旧 opts 比对（相同则不重建）→ 临时建新 client 并探活 →
     * 探活成功则关闭旧 client 切换引用、刷新 availability；失败则关闭新 client、
     * <b>保留旧 client</b>、availability 标红。
     *
     * @return 重试后的 {@link Availability}（前端直接展示）
     */
    public Availability reload(FarmParameterInter params) {
        return tryReload(params);
    }

    private synchronized Availability tryReload(FarmParameterInter params) {
        EsClientFactory.Options opts = readOptions(params);

        // 与旧 opts 相同：跳过重建（避免无谓切换 + 保留 ensured 标记）
        EsClientFactory.Options oldOpts = optsRef.get();
        if (opts.equals(oldOpts) && clientRef.get() != null) {
            return availabilityRef.get();
        }

        // 临时建新 client + 探活
        RestCandidate candidate;
        try {
            candidate = buildAndProbe(opts);
        } catch (Exception e) {
            // 建 client 阶段就失败（如非法 port），没建出新 client
            Availability av = Availability.unavailable("建 ES 客户端失败：" + e.getMessage());
            availabilityRef.set(av);
            log.warn("ES reload 失败（建客户端阶段），保留旧 client：{}", e.getMessage());
            return av;
        }
        if (candidate.probeError() != null) {
            // 探活失败：关闭新 client，保留旧 client
            safeClose(candidate.rest());
            Availability av = Availability.unavailable("ES 探活失败：" + candidate.probeError());
            availabilityRef.set(av);
            log.warn("ES reload 失败（探活阶段），保留旧 client：{}:{} - {}",
                    opts.host(), opts.port(), candidate.probeError());
            return av;
        }

        // 探活成功：切换引用，关闭旧 client
        RestClient oldRest = restRef.getAndSet(candidate.rest());
        clientRef.set(candidate.client());
        optsRef.set(opts);
        // 索引 ensure 标记失效：新 client 不一定见过这些索引（理论上 ES 端索引持久，但 reload
        // 后保险起见重 ensure 一次是 cheap 的；这里只清标记，ensure 由业务方调 holder 时触发）
        ensuredIndexes.clear();
        if (oldRest != null) {
            safeClose(oldRest);
        }
        Availability av = Availability.available(formatTarget(opts));
        availabilityRef.set(av);
        log.info("ES client reload 成功：{}（重建索引 ensure 标记已清空）", formatTarget(opts));
        return av;
    }

    /**
     * 业务方在第一次用某索引前调：client 不可用返回 false；已 ensure 返回 true；否则
     * 委托给 {@link IndexEnsurer} 执行 ensure，成功则记标记。
     */
    public boolean ensureIndex(String indexName) {
        if (clientRef.get() == null) {
            return false;
        }
        if (ensuredIndexes.contains(indexName)) {
            return true;
        }
        if (indexEnsurer.ensure(indexName)) {
            ensuredIndexes.add(indexName);
            return true;
        }
        return false;
    }

    /** {@code EsIndexInitializer} 启动期注入；不暴露 set 方法防止运行期覆盖。 */
    public void registerIndexEnsurer(IndexEnsurer ensurer) {
        if (ensurer == null) {
            throw new IllegalArgumentException("IndexEnsurer 不能为 null");
        }
        this.indexEnsurer = ensurer;
    }

    /** Spring 容器关闭时调用，释放当前 client。 */
    public void close() {
        RestClient old = restRef.getAndSet(null);
        clientRef.set(null);
        optsRef.set(null);
        ensuredIndexes.clear();
        if (old != null) {
            safeClose(old);
        }
    }

    // ---- 私有工具 ----

    private static EsClientFactory.Options readOptions(FarmParameterInter params) {
        EsClientFactory.Options defaults = EsClientFactory.Options.defaults();
        String host = paramOrDefault(params, EsSearchAutoConfiguration.PARAM_HOST, defaults.host());
        int port = paramIntOrDefault(params, EsSearchAutoConfiguration.PARAM_PORT, defaults.port());
        String scheme = paramOrDefault(params, EsSearchAutoConfiguration.PARAM_SCHEME, defaults.scheme());
        String username = blankToNull(params.getStringParameter(EsSearchAutoConfiguration.PARAM_USERNAME));
        String password = blankToNull(params.getStringParameter(EsSearchAutoConfiguration.PARAM_PASSWORD));
        int connectTimeout = paramIntOrDefault(params, EsSearchAutoConfiguration.PARAM_CONNECT_TIMEOUT, defaults.connectTimeoutMillis());
        int socketTimeout = paramIntOrDefault(params, EsSearchAutoConfiguration.PARAM_SOCKET_TIMEOUT, defaults.socketTimeoutMillis());
        return new EsClientFactory.Options(host, port, scheme, username, password, connectTimeout, socketTimeout);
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

    private static String formatTarget(EsClientFactory.Options opts) {
        return opts.scheme() + "://" + opts.host() + ":" + opts.port();
    }

    private static void safeClose(RestClient rest) {
        if (rest == null) {
            return;
        }
        try {
            rest.close();
        } catch (Exception e) {
            log.warn("关闭 ES RestClient 失败", e);
        }
    }

    /**
     * 临时建 client 并探活：把"建"和"探"打包，避免失败时回滚步骤散落各处。
     */
    private static RestCandidate buildAndProbe(EsClientFactory.Options opts) {
        RestClient rest = EsClientFactory.buildRestClient(opts);
        ElasticsearchClient client = EsClientFactory.buildClient(rest);
        try {
            client.info();
            return new RestCandidate(rest, client, null);
        } catch (Exception e) {
            return new RestCandidate(rest, client, e.getMessage());
        }
    }

    /** 内部候选值：包含新建的 client 与探活错误（无错误表示成功）。 */
    private record RestCandidate(RestClient rest, ElasticsearchClient client, String probeError) {}

    /**
     * 索引 ensure 委托接口：{@code EsIndexInitializer} 实现并通过
     * {@link #registerIndexEnsurer(IndexEnsurer)} 注入到 holder。
     * 返回 true 表示 ensure 成功（索引已存在或新建成功）。
     */
    public interface IndexEnsurer {
        boolean ensure(String indexName);
    }
}
