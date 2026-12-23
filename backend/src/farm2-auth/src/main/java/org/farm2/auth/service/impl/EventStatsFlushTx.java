package org.farm2.auth.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.auth.dao.EventStatsDao;
import org.farm2.auth.domain.EventStats;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 事件统计批量落库的事务组件。
 * <p>
 * 独立 bean 存在的原因：原实现由 EventStatsServiceImpl.flushToDB 经 this 调用
 * flushToDBInternal，Spring 事务代理被绕过，批量写入实际无事务、失败半提交。
 * 调用方经本 bean（注入代理）调用，{@link #flush} 整体在一个事务内执行。
 */
@Slf4j
@Component
public class EventStatsFlushTx {

    /**
     * IN 查询最大数量限制（防止 SQL 过长）
     */
    private static final int MAX_IN_SIZE = 1000;

    @Autowired
    private EventStatsDao eventStatsDao;

    /**
     * 批量 upsert 缓存统计，整体在一个事务内；单条失败的条目收集后返回，
     * 由调用方放回缓存（底层 JDBC 单语句失败不污染事务，后续语句可继续）。
     *
     * @param tempCache 待落库统计
     * @return 落库失败的条目
     */
    @Transactional(rollbackFor = Exception.class)
    public List<Map.Entry<String, EventStats>> flush(Map<String, EventStats> tempCache) {
        Map<String, EventStats> existingMap = queryExistingStats(tempCache);
        List<Map.Entry<String, EventStats>> failedEntries = new ArrayList<>();

        for (Map.Entry<String, EventStats> entry : tempCache.entrySet()) {
            String cacheKey = entry.getKey();
            EventStats stats = entry.getValue();
            try {
                EventStats existing = existingMap.get(cacheKey);
                if (existing != null) {
                    existing.setEventcount(existing.getEventcount() + stats.getEventcount());
                    existing.setEtime(stats.getEtime());
                    eventStatsDao.update(existing);
                    log.debug("更新事件统计记录：{} count={}", cacheKey, existing.getEventcount());
                } else {
                    FarmDbFields.initInsertBean(stats, FarmUserContextLoader.getCurrentUser());
                    eventStatsDao.insert(stats);
                    log.debug("插入事件统计记录：{} count={}", cacheKey, stats.getEventcount());
                }
            } catch (Exception e) {
                log.error("刷新单条事件统计失败：key={}, error={}", cacheKey, e.getMessage(), e);
                failedEntries.add(entry);
            }
        }
        return failedEntries;
    }

    /**
     * 批量查询已存在的统计记录
     */
    private Map<String, EventStats> queryExistingStats(Map<String, EventStats> tempCache) {
        Map<String, List<EventStats>> groupedByYmd = tempCache.values().stream()
                .collect(Collectors.groupingBy(EventStats::getYmd));

        Map<String, EventStats> existingMap = new HashMap<>();

        for (Map.Entry<String, List<EventStats>> entry : groupedByYmd.entrySet()) {
            String ymd = entry.getKey();
            List<EventStats> statsList = entry.getValue();

            // 构建查询条件
            DataQuery query = DataQuery.getInstance().addRule(new DBRule("YMD", ymd, "="));

            if (statsList.size() <= MAX_IN_SIZE) {
                List<String> actionTypes = statsList.stream()
                        .map(EventStats::getActiontype).distinct().toList();
                List<String> objTypes = statsList.stream()
                        .map(EventStats::getObjtype).distinct().toList();

                if (actionTypes.size() == 1) {
                    query.addRule(new DBRule("ACTIONTYPE", actionTypes.get(0), "="));
                } else {
                    query.addRule(new WhereInRule("ACTIONTYPE", new HashSet<>(actionTypes)));
                }

                if (objTypes.size() == 1) {
                    query.addRule(new DBRule("OBJTYPE", objTypes.get(0), "="));
                } else {
                    query.addRule(new WhereInRule("OBJTYPE", new HashSet<>(objTypes)));
                }
            }

            query.setPageSizeAll();

            try {
                List<EventStats> existingList = eventStatsDao.queryData(query.setCount(false))
                        .getData(EventStats.class);
                if (existingList != null) {
                    for (EventStats stat : existingList) {
                        String key = stat.getActiontype() + "_" + stat.getObjtype() + "_" + stat.getYmd();
                        existingMap.put(key, stat);
                    }
                }
            } catch (Exception e) {
                log.warn("查询已存在统计记录失败：ymd={}, error={}", ymd, e.getMessage());
                //查询失败不影响后续处理，当作新记录插入
            }
        }

        return existingMap;
    }
}
