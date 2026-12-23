package org.farm2.base.event;

/**
 * 事件处理车道：处理器按车道分组，每个车道独立单线程池，
 * 一个车道的处理器阻塞/变慢不会拖累其他车道（如索引重建卡住不影响审计落库与通知）。
 */
public enum EventLane {
    /**
     * 审计落库：事件日志写入、登录时间/授权处理
     */
    AUDIT("审计落库"),
    /**
     * 消息通知：站内消息发送、社交数据（访问计数等）
     */
    NOTIFY("消息通知"),
    /**
     * 检索索引：全文索引重建、RAG 切片
     */
    INDEX("检索索引"),
    /**
     * 默认：缓存清理、预览生成、知识/分类附带处理等
     */
    DEFAULT("默认");

    private final String title;

    EventLane(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
