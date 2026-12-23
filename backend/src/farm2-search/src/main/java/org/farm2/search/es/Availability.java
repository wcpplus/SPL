package org.farm2.search.es;

/**
 * ES 客户端可用性快照：供前端展示与决策。
 *
 * <p>三态：{@link Status#AVAILABLE} / {@link Status#UNAVAILABLE} / {@link Status#UNKNOWN}。
 * 序列化时所有字段直接走 record 组件名（status / message / target），
 * 前端 {@code lucene_page.vue} 读这三个字段渲染状态徽章。
 *
 * <p>不要把 ES {@code cluster.health} 的 GREEN/YELLOW/RED 与本枚举混淆：
 * <ul>
 *   <li>{@link Status#AVAILABLE} 仅表示"客户端能连上 + 探活 info() 成功"，不代表集群健康；</li>
 *   <li>集群健康独立从 {@code searchEngineManager.engineInfo().health()} 取，GREEN/YELLOW/RED/UNKNOWN。</li>
 * </ul>
 */
public record Availability(Status status, String message, String target) {

    public enum Status {
        /** 客户端已建连，info() 探活成功。 */
        AVAILABLE,
        /** 客户端不可用（连不上、建 client 失败、探活抛异常等），message 含错误详情。 */
        UNAVAILABLE,
        /** 启动后从未尝试过连接（极端场景，正常不应出现）。 */
        UNKNOWN
    }

    public static Availability available(String target) {
        return new Availability(Status.AVAILABLE, null, target);
    }

    public static Availability unavailable(String message) {
        return new Availability(Status.UNAVAILABLE, message, null);
    }

    public static Availability unknown() {
        return new Availability(Status.UNKNOWN, null, null);
    }

    public boolean isAvailable() {
        return status == Status.AVAILABLE;
    }
}
