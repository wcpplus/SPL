package org.farm2.base.event.face;

import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/**
 * 内容日志类（功能：在内存中记录一组日志内容，方便管理员短期回顾执行细节，通过缓存控制存储时间）
 * <p>
 * 特性：
 * - 线程安全
 * - 日志最多保留 MAX_LOGS 条（防内存溢出）
 * - 自动过期由底层缓存（FarmCaches）控制
 */
public class FarmRamLogs {

    // 最大日志条数（可根据需要调整或从配置读取）
    private static final int MAX_LOGS = 1000;

    // 全局写锁（简单场景足够；高并发可改为 per-ramId 锁）
    private static final ReentrantLock globalLock = new ReentrantLock();

    /**
     * 记录一条新日志（追加到末尾）
     *
     * @param ramId 对象ID
     * @param msg   日志内容（不能为 null）
     */
    public static void log(String ramId, String msg) {
        if (ramId == null || msg == null) {
            return;
        }
        updateLogs(ramId, list -> list.add(msg));
    }

    /**
     * 将内容追加到最新一条日志的末尾（如果存在日志）
     *
     * @param ramId 对象ID
     * @param suffix 要追加的内容（不能为 null）
     */
    public static void appendToLastLog(String ramId, String suffix) {
        if (ramId == null || suffix == null) {
            return;
        }
        updateLogs(ramId, list -> {
            if (!list.isEmpty()) {
                int lastIndex = list.size() - 1;
                list.set(lastIndex, list.get(lastIndex) + suffix);
            }
            // 若无日志，静默忽略（也可抛异常，根据业务决定）
        });
    }

    /**
     * 【兼容旧接口】等同于 {@link #appendToLastLog(String, String)}
     */
    public static void logNextTail(String ramId, String msg) {
        appendToLastLog(ramId, msg);
    }

    /**
     * 获取指定对象的日志列表（按时间顺序，最早在前）
     *
     * @param ramId 对象ID
     * @return 不可变日志列表；若无日志或 ramId 为 null，返回空列表（非 null）
     */
    public static List<String> getLogs(String ramId) {
        if (ramId == null) {
            return Collections.emptyList();
        }
        List<String> logs = FarmCaches.getInstance().getCacheData(ramId, FarmCacheKeys.FARM_RAM_LOGS);
        return logs != null ? Collections.unmodifiableList(logs) : Collections.emptyList();
    }

    /**
     * 判断指定对象是否存在日志
     *
     * @param objId 对象ID
     * @return true 如果存在至少一条日志
     */
    public static boolean hasLogs(String objId) {
        return !getLogs(objId).isEmpty();
    }

    // ------------------- 内部工具方法 -------------------

    /**
     * 安全地更新日志列表（加锁 + 防御性复制 + 截断）
     */
    private static void updateLogs(String ramId, Consumer<List<String>> updater) {
        globalLock.lock();
        try {
            // 从缓存获取现有日志
            List<String> existing = FarmCaches.getInstance()
                    .getCacheData(ramId, FarmCacheKeys.FARM_RAM_LOGS);

            List<String> logs = (existing == null) ? new ArrayList<>() : new ArrayList<>(existing);

            // 执行具体更新逻辑（add 或 append）
            updater.accept(logs);

            // 限制最大长度，防止内存溢出
            if (logs.size() > MAX_LOGS) {
                // 保留最新的 MAX_LOGS 条（丢弃最旧的）
                logs = new ArrayList<>(logs.subList(logs.size() - MAX_LOGS, logs.size()));
            }

            // 写回缓存
            FarmCaches.getInstance().putCacheData(ramId, logs, FarmCacheKeys.FARM_RAM_LOGS);
        } finally {
            globalLock.unlock();
        }
    }
}