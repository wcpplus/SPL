package org.farm2.search.api;

import java.util.function.Function;

/**
 * 按逻辑索引名（{@code "main"} / {@code "rag"}）获取对应的检索/写入引擎。
 * <p>
 * 不同后端（Lucene 目录 / ES index）各自实现并由 Spring 按
 * {@code farm2.search.engine} 条件装配。业务层只依赖本接口，不感知底层实现。
 */
public interface SearchEngineManager {

    /** 主索引逻辑名（知识/问答/课程/任务/附件）。 */
    String INDEX_MAIN = "main";
    /** RAG 索引逻辑名（分块 + 向量）。 */
    String INDEX_RAG = "rag";

    /** 获取指定逻辑索引的全文检索引擎。 */
    SearchEngine getSearchEngine(String index);

    /** 获取指定逻辑索引的混合检索引擎（RAG 用；主索引不支持时抛 UnsupportedOperationException）。 */
    HybridSearchEngine getHybridSearchEngine(String index);

    /** 获取指定逻辑索引的写入引擎。 */
    IndexEngine getIndexEngine(String index);

    /** 主索引全文检索引擎的便捷方法。 */
    default SearchEngine main() {
        return getSearchEngine(INDEX_MAIN);
    }

    /** RAG 混合检索引擎的便捷方法。 */
    default HybridSearchEngine rag() {
        return getHybridSearchEngine(INDEX_RAG);
    }

    /**
     * 引擎自身的运行时元信息（名称 / 版本 / 健康状态），供仪表盘展示。
     *
     * @param name    引擎显示名（"Lucene" / "Elasticsearch"）
     * @param version 引擎版本（Lucene 取核心包版本，ES 取集群版本）；未知为 null
     * @param health  健康状态：GREEN / YELLOW / RED / UNKNOWN
     */
    record EngineInfo(String name, String version, String health) {
    }

    /**
     * 返回当前后端引擎的元信息。默认实现返回 unknown/UNKNOWN，由具体后端重写。
     * 读取失败时实现应返回 UNKNOWN 而非抛异常，以免影响整页其余数据。
     */
    default EngineInfo engineInfo() {
        return new EngineInfo("unknown", null, "UNKNOWN");
    }

    /**
     * ES 后端客户端可用性快照。供前端"索引管理"页展示状态徽章 + 控制"重新连接"按钮。
     *
     * <p>本方法是 {@code SearchEngineManager} 对 ES 后端的"逃生舱"：业务层只在需要展示
     * ES 连接状态时调一次，避免直接依赖 {@code org.farm2.search.es} 包。Lucene 后端
     * 走默认实现返回 {@link EsBackendStatus#unsupported()}，前端据此判断"不展示"。
     *
     * <p>实现约束：
     * <ul>
     *   <li>ES 实现必须 <b>不抛异常</b>（即使 client 不可用也返回 {@link Status#UNAVAILABLE}）；</li>
     *   <li>读取失败时返回 UNAVAILABLE + message，而非抛异常拖垮整页。</li>
     * </ul>
     */
    default EsBackendStatus esAvailability() {
        return EsBackendStatus.unsupported();
    }

    /**
     * 根据最新参数重建 ES 客户端连接（运维在参数页改完配置后调一次）。
     *
     * <p>设计动机：早期 ES 客户端在 Spring 启动时构造一次，绑死 host/port/账密，参数改了
     * 也不生效；现在统一改用 {@code EsClientHolder} 持有可热替换的 client 引用。
     *
     * <p>入参 {@code paramReader}：业务层把参数读取适配为 {@code Function<String, String>}
     * 注入，避免本接口耦合到具体参数实现（{@code org.farm2.base.parameter.FarmParameterInter}）。
     * ES 实现内部自行映射 {@code paramReader} 调用的参数名（如
     * {@code farm2.config.es.host/port/...}）。
     *
     * <p>实现约束：
     * <ul>
     *   <li>Lucene 后端：默认实现抛 {@link UnsupportedOperationException}；</li>
     *   <li>ES 后端：失败时<b>保留旧 client</b>，availability 标红；探活成功后切换。
     *       返回的 {@link EsBackendStatus} 包含最新状态，前端据此刷新徽章。</li>
     * </ul>
     *
     * @param paramReader 参数 key → 字符串值；返回 null 表示该参数未设置
     * @return 重试后的可用性快照
     * @throws UnsupportedOperationException Lucene 后端调用时
     */
    default EsBackendStatus esReload(Function<String, String> paramReader) {
        throw new UnsupportedOperationException("当前检索后端不支持 ES reload（仅 Elasticsearch 模式可用）");
    }

    /**
     * ES 客户端可用性的 API 层抽象（不依赖任何后端细节）。
     *
     * <p>三态：
     * <ul>
     *   <li>{@link Status#AVAILABLE}：客户端能连上 + 探活 info() 成功；</li>
     *   <li>{@link Status#UNAVAILABLE}：客户端不可用（连不上、建 client 失败、探活抛异常等）；
     *       {@link #message()} 含错误详情；</li>
     *   <li>{@link Status#UNSUPPORTED}：当前引擎不是 ES（如 Lucene），前端不应展示 ES 相关 UI。</li>
     * </ul>
     *
     * <p>不要把 ES {@code cluster.health} 的 GREEN/YELLOW/RED 与本枚举混淆：集群健康独立从
     * {@link #engineInfo()}{@code .health()} 取。
     */
    record EsBackendStatus(Status status, String message, String target) {

        public enum Status {
            AVAILABLE,
            UNAVAILABLE,
            UNSUPPORTED
        }

        public static EsBackendStatus available(String target) {
            return new EsBackendStatus(Status.AVAILABLE, null, target);
        }

        public static EsBackendStatus unavailable(String message) {
            return new EsBackendStatus(Status.UNAVAILABLE, message, null);
        }

        public static EsBackendStatus unsupported() {
            return new EsBackendStatus(Status.UNSUPPORTED, null, null);
        }

        public boolean isAvailable() {
            return status == Status.AVAILABLE;
        }
    }
}
