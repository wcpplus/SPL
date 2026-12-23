package org.farm2.openplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 取数时间窗
 * <p>
 * 打卡流水按时间窗拉取（本质是"按时间查"，不是增量游标）：
 * 模块内部会在 {@code from} 侧自动扩展重叠区间，避免边界抖动导致漏数。
 *
 * @author farm2-openplatform
 */
@Data
@AllArgsConstructor
public class TpTimeWindow {

    /**
     * 开始时间（含）
     */
    private LocalDateTime from;

    /**
     * 结束时间（含）
     */
    private LocalDateTime to;

    /**
     * 构造时间窗
     *
     * @param from 开始时间
     * @param to   结束时间
     * @return 时间窗
     */
    public static TpTimeWindow of(LocalDateTime from, LocalDateTime to) {
        return new TpTimeWindow(from, to);
    }

    /**
     * 构造"最近 N 小时"的时间窗（以当前时间为终点）
     *
     * @param hours 小时数
     * @return 时间窗
     */
    public static TpTimeWindow lastHours(int hours) {
        LocalDateTime to = LocalDateTime.now(org.farm2.openplatform.support.TpTimes.ZONE);
        return new TpTimeWindow(to.minusHours(hours), to);
    }

    /**
     * 跨度
     *
     * @return 时间跨度
     */
    public Duration span() {
        if (from == null || to == null) {
            return Duration.ZERO;
        }
        return Duration.between(from, to);
    }

    /**
     * 时间窗是否合法
     *
     * @return 是否合法
     */
    public boolean isValid() {
        return from != null && to != null && to.isAfter(from);
    }
}
