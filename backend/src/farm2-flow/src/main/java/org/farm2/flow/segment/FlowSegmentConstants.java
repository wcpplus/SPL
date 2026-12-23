package org.farm2.flow.segment;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 自动推进段的共享参数与时间工具。
 *
 * @author SPL
 */
public final class FlowSegmentConstants {
    private FlowSegmentConstants() {
    }

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /** 认领租约长度（秒）：须大于 AI 节点超时上限（60s）并留余量 */
    public static final int LEASE_SECONDS = 90;
    /** 系统性异常最大重试次数（超过置实例异常） */
    public static final int RETRY_MAX = 5;
    /** 退避基数 / 封顶（秒，指数 2/4/8/16/32） */
    public static final int BACKOFF_BASE_SECONDS = 2;
    public static final int BACKOFF_MAX_SECONDS = 32;
    /** 扫描器每批处理条数 */
    public static final int SCAN_BATCH = 50;
    /** 租约回收上限（防 handler 永久挂起；超过置失败） */
    public static final int RECLAIM_MAX = 10;

    /** 当前时刻 v14 */
    public static String now14() {
        return LocalDateTime.now().format(FMT);
    }

    /** 从当前起续租 LEASE_SECONDS 的到期时刻 v14 */
    public static String lease14() {
        return LocalDateTime.now().plusSeconds(LEASE_SECONDS).format(FMT);
    }

    /** 第 retry 次重试（retry 从 1）的退避秒数 */
    public static int backoffSeconds(int retry) {
        return Math.min(BACKOFF_BASE_SECONDS * (1 << (retry - 1)), BACKOFF_MAX_SECONDS);
    }
}
