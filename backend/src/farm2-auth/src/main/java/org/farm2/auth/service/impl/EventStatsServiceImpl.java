package org.farm2.auth.service.impl;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.EventLog;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.auth.dao.EventStatsDao;
import org.farm2.auth.domain.EventStats;
import org.farm2.auth.service.EventStatsServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 事件日志统计服务实现（优化版）
 * <p>
 * 核心功能：
 * 1. 事件统计缓存：使用内存缓存减少数据库频繁写入
 * 2. 批量刷新机制：支持阈值触发和定时刷新
 * 3. 线程安全保障：锁与事务分离，防止并发刷新和数据竞争
 * 4. 应用生命周期管理：优雅关闭时刷新缓存数据
 * <p>
 * 优化要点：
 * - 锁范围最小化：只在操作缓存时加锁，数据库操作在事务中独立执行
 * - 批量查询优化：按完整条件批量查询，避免 N+1 问题
 * - 失败记录统一处理：避免部分失败导致的数据不一致
 * - IN 查询保护：防止查询条件过大
 *
 * @author cbtg自动生成  2026-2-23 18:43:15
 */
@Service
@Slf4j
public class EventStatsServiceImpl implements EventStatsServiceInter {

    @Autowired
    private EventStatsDao eventStatsDao;
    @Autowired
    private EventStatsFlushTx eventStatsFlushTx;

    // 缓存事件统计信息，key为"actiontype_objtype_ymd"格式
    private final Map<String, EventStats> statsCache = new ConcurrentHashMap<>();

    // 缓存锁，只在操作缓存时加锁
    private final ReentrantLock cacheLock = new ReentrantLock();

    // 上次刷新时间
    private volatile long lastFlushTime = System.currentTimeMillis();

    // 刷新状态标记，防止并发刷新
    private final AtomicBoolean isFlushing = new AtomicBoolean(false);

    // 刷新失败计数器（用于监控）
    private final AtomicInteger flushFailCount = new AtomicInteger(0);

    // 日期格式化器常量
    private static final DateTimeFormatter YMD_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");

    // 添加线程池配置
    private final ExecutorService flushExecutor = Executors.newSingleThreadExecutor(
            r -> new Thread(r, "EventStats-Flush-Thread")
    );
    // ==================== CRUD 基础方法 ====================

    @Transactional
    @Override
    public EventStats insertEventStatsEntity(EventStats eventStats) {
        FarmDbFields.initInsertBean(eventStats, FarmUserContextLoader.getCurrentUser());
        eventStatsDao.insert(eventStats);
        return eventStats;
    }

    @Transactional
    @Override
    public EventStats editEventStatsEntity(EventStats eventStats) {
        EventStats saveEventStats = getEventStatsById(eventStats.getId());
        FarmExceptionUtils.throwNullEx(saveEventStats, I18n.msg("事件日志不存在:?", eventStats.getId()));

        saveEventStats.setActiontype(eventStats.getActiontype());
        saveEventStats.setObjtype(eventStats.getObjtype());
        saveEventStats.setYmd(eventStats.getYmd());
        saveEventStats.setYm(eventStats.getYm());
        saveEventStats.setY(eventStats.getY());
        saveEventStats.setEventcount(eventStats.getEventcount());
        saveEventStats.setEtime(eventStats.getEtime());

        FarmDbFields.initUpdateBean(saveEventStats, FarmUserContextLoader.getCurrentUser());
        eventStatsDao.update(saveEventStats);
        return saveEventStats;
    }

    @Transactional
    @Override
    public EventStats getEventStatsById(String id) {
        return eventStatsDao.findById(id);
    }

    @Override
    public List<EventStats> getEventStatss(DataQuery query) {
        return eventStatsDao.queryData(query.setCount(false)).getData(EventStats.class);
    }

    @Transactional
    @Override
    public DataResult searchEventStats(DataQuery query) {
        return eventStatsDao.queryData(query);
    }

    @Override
    public int getEventStatsNum(DataQuery query) {
        return eventStatsDao.countData(query);
    }

    @Transactional
    @Override
    public void delEventStats(String id) {
        eventStatsDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return eventStatsDao.countData(query);
    }

    // ==================== 核心缓存方法 ====================

    @Override
    public void recordEventStats(EventLog log) {
        if (log == null || StringUtils.isBlank(log.getActiontype()) || StringUtils.isBlank(log.getObjtype())) {
            return;
        }

        String ymd = getCurrentYmd();
        String cacheKey = generateCacheKey(log.getActiontype(), log.getObjtype(), ymd);

        // 只在操作缓存时加锁，范围最小化
        cacheLock.lock();
        try {
            // 获取或创建统计记录
            EventStats stats = statsCache.computeIfAbsent(cacheKey, k -> createNewStats(log, ymd));

            // 增加计数
            stats.setEventcount(stats.getEventcount() + 1);
            stats.setEtime(FarmTimeTool.getTimeDate14());

            // 检查是否需要刷新到数据库
            // 缓存刷新阈值，达到此数量时自动刷新到数据库
            int flushThreshold = 100;
            if (statsCache.size() >= flushThreshold) {
                // 异步刷新，避免阻塞写入线程
                triggerFlushAsync();
            }
        } finally {
            cacheLock.unlock();
        }
    }

    /**
     * 创建新的统计记录
     */
    private EventStats createNewStats(EventLog log, String ymd) {
        EventStats newStats = new EventStats();
        newStats.setId(UUID.randomUUID().toString().replace("-", ""));
        newStats.setActiontype(log.getActiontype());
        newStats.setObjtype(log.getObjtype());
        newStats.setYmd(ymd);
        newStats.setYm(ymd.substring(0, 6)); // yyyyMM
        newStats.setY(ymd.substring(0, 4));   // yyyy
        newStats.setEventcount(0);
        newStats.setEtime(FarmTimeTool.getTimeDate14());
        return newStats;
    }

    /**
     * 触发异步刷新（避免阻塞写入线程）
     */
    private void triggerFlushAsync() {
        if (isFlushing.get() || isShuttingDown.get()) {
            return;
        }
        flushExecutor.execute(this::flushToDB);
    }

    /**
     * 将缓存事件统计刷新到数据库中
     */
    @Override
    public void flushToDB() {
        // 防止并发刷新
        if (!isFlushing.compareAndSet(false, true)) {
            log.debug("已有刷新任务在执行，跳过本次刷新");
            return;
        }

        try {
            // 1. 快速检查，避免不必要的锁竞争
            if (statsCache.isEmpty()) {
                log.debug("缓存为空，无需刷新");
                return;
            }

            // 2. 只在复制缓存时加锁（范围最小化）
            Map<String, EventStats> tempCache;
            cacheLock.lock();
            try {
                if (statsCache.isEmpty()) {
                    return;
                }
                tempCache = new HashMap<>(statsCache);
                statsCache.clear();
                lastFlushTime = System.currentTimeMillis();
            } finally {
                cacheLock.unlock();
            }

            log.info("开始刷新事件统计缓存到数据库，共 {} 条记录", tempCache.size());

            // 3. 经独立事务 bean 批量落库（不能 this 自调用，否则事务代理被绕过）
            List<Map.Entry<String, EventStats>> failedEntries = eventStatsFlushTx.flush(tempCache);
            if (!failedEntries.isEmpty()) {
                log.warn("有 {} 条记录刷新失败，将重新放入缓存", failedEntries.size());
                putFailedStatsBack(failedEntries);
            }

            log.info("事件统计缓存刷新完成");

        } catch (Exception e) {
            log.error("刷新事件统计缓存失败", e);
            flushFailCount.incrementAndGet();
        } finally {
            isFlushing.set(false);
        }
    }

    /**
     * 将失败的记录重新放回缓存
     */
    private void putFailedStatsBack(List<Map.Entry<String, EventStats>> failedEntries) {
        cacheLock.lock();
        try {
            for (Map.Entry<String, EventStats> entry : failedEntries) {
                String cacheKey = entry.getKey();
                EventStats failedStats = entry.getValue();

                statsCache.merge(cacheKey, failedStats, (existing, newStat) -> {
                    existing.setEventcount(existing.getEventcount() + newStat.getEventcount());
                    existing.setEtime(newStat.getEtime());
                    return existing;
                });
            }
            log.debug("失败记录已重新放入缓存，当前缓存大小：{}", statsCache.size());
        } finally {
            cacheLock.unlock();
        }
    }

    // ==================== 定时任务 ====================

    /**
     * 定时任务：每5分钟自动刷新缓存到数据库
     */
    @Scheduled(fixedDelay = 300000) // 5分钟 = 300000毫秒
    public void scheduledFlush() {
        long currentTime = System.currentTimeMillis();
        // 如果距离上次刷新超过5分钟，或者缓存不为空，则执行刷新
        if ((currentTime - lastFlushTime) >= 300000 || !statsCache.isEmpty()) {
            log.info("定时任务触发事件统计刷新");
            flushToDB();
        }
    }

    // ==================== 辅助方法 ====================

    /**
     * 生成缓存key
     */
    private String generateCacheKey(String actiontype, String objtype, String ymd) {
        return actiontype + "_" + objtype + "_" + ymd;
    }

    /**
     * 获取当前日期yyyyMMdd格式
     */
    private String getCurrentYmd() {
        return LocalDate.now().format(YMD_FORMATTER);
    }

    // ==================== 监控与管理方法 ====================

    /**
     * 获取缓存大小（用于监控）
     */
    public int getCacheSize() {
        return statsCache.size();
    }

    /**
     * 获取刷新失败次数（用于监控）
     */
    public int getFlushFailCount() {
        return flushFailCount.get();
    }

    /**
     * 获取刷新状态
     */
    public boolean isFlushing() {
        return isFlushing.get();
    }

    /**
     * 清空缓存（谨慎使用）
     */
    public void clearCache() {
        cacheLock.lock();
        try {
            statsCache.clear();
            log.info("事件统计缓存已清空");
        } finally {
            cacheLock.unlock();
        }
    }

    // 需要添加关闭标志
    private final AtomicBoolean isShuttingDown = new AtomicBoolean(false);

    @PreDestroy
    public void onDestroy() {
        log.info("应用关闭，开始刷新剩余缓存数据，当前缓存大小：{}", statsCache.size());

        // 设置关闭标志，防止异步刷新
        isShuttingDown.set(true);

        // 执行最后一次同步刷新
        flushToDB();

        // 关闭线程池
        flushExecutor.shutdown();
        try {
            if (!flushExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                flushExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            flushExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }

        log.info("应用关闭完成");
    }
}