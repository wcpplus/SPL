package org.farm2.base.event;

/**
 * 事件入队回执（P5-R4c）：与旧 {@code Farm2Events.emit} 的"发完即走、队列满静默丢弃"不同，
 * 回执口 {@code Farm2Events.emitWithReceipt} 显式告知调用方事件是否被总线接受，
 * 供结果规则派发把成功/失败可靠回写到 perf_rrun 状态机。
 *
 * @param status 接受状态
 * @param reason 被拒原因（ACCEPTED 时为 null），用于落 perf_rrun.LASTERROR
 */
public record EventReceipt(Status status, String reason) {

    /** 总线接受状态 */
    public enum Status {
        /** 已入队，等待 dispatcher 异步分发 */
        ACCEPTED,
        /** 被拒（队列满/入队失败等），调用方应把记录转待人工 */
        REJECTED
    }

    public static EventReceipt accepted() {
        return new EventReceipt(Status.ACCEPTED, null);
    }

    public static EventReceipt rejected(String reason) {
        return new EventReceipt(Status.REJECTED, reason);
    }

    /** 是否被总线接受（静态工厂 {@link #accepted()} 与此实例判断不同名，避免 record 内签名冲突） */
    public boolean isAccepted() {
        return status == Status.ACCEPTED;
    }
}
