package org.farm2.auth.service;

import org.farm2.auth.domain.EventLog;
import org.farm2.auth.domain.EventStats;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 事件日志
 *
 * @author cbtg自动生成  2026-2-23 18:43:15
 */
public interface EventStatsServiceInter {

    public EventStats insertEventStatsEntity(EventStats eventStats);

    public EventStats editEventStatsEntity(EventStats eventStats);

    public void delEventStats(String id);

    public EventStats getEventStatsById(String id);

    public List<EventStats> getEventStatss(DataQuery query);

    public DataResult searchEventStats(DataQuery query);

    public int getEventStatsNum(DataQuery query);

    public int getNum(DataQuery query);

    /**
     * 记录到统计信息中，但是每条都记录会占用性能，所以添加一个缓存，当凑够一波再更新（最好按照时间比如每5分钟写入一次，或多少条记录一次）
     *
     * @param log
     */
    public void recordEventStats(EventLog log);

    /**
     * 将缓存事件统计刷新到数据库中
     */
    public void flushToDB();
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
