package org.farm2.flow.timer;

/**
 * 定时行已到触发时间的事务事件（v0.10.0 联调优化）：
 * TIMER 节点落库时若 TRIGGERTIME 已不晚于当前时间，引擎在事务内发布本事件；
 * {@link FlowTimerDueListener} 在事务提交后立即走认领链路（毫秒级推进），
 * 60s 扫描器保留为兜底——认领 0→1 条件更新保证两条路径永不重复推进。
 *
 * @author SPL
 */
public class FlowTimerDueEvent {

    private final String timerId;

    public FlowTimerDueEvent(String timerId) {
        this.timerId = timerId;
    }

    public String getTimerId() {
        return timerId;
    }
}
