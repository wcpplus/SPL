package org.farm2.base.event;

/**
 * 事件级别：
 * - AUDIT：审计类事件，事件记录在业务事务内同步写入（崩溃零丢失），提交后异步分发副作用；
 * - NORMAL：普通事件，事务提交后经内存队列异步落库；
 * - EPHEMERAL：瞬态事件（刷新通知等），不落事件日志。
 */
public enum EventLevel {
    AUDIT("审计"),
    NORMAL("普通"),
    EPHEMERAL("瞬态");

    private final String title;

    EventLevel(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }
}
