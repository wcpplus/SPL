package org.farm2.auth.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.auth.domain.EventStats;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**事件日志 
 * @author cbtg自动生成  2026-2-23 18:43:15 
 */
@Repository
public class EventStatsDao extends SuperDao {
    @Autowired
    private EventStatsMapper eventStatsMapper;
    private static String TABLE_NAME = "FARM2_AUTH_EVENTSTATS";
    private static String PRIMARY_KEY = "ID";


    public EventStats findById(String id) {
        return eventStatsMapper.findById(TABLE_NAME, id);
    }

    public List<EventStats> findAll() {
        return eventStatsMapper.findAll(TABLE_NAME);
    }

    public void insert(EventStats eventStats) {
        insert(eventStatsMapper, eventStats, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(EventStats eventStats) {
        update(eventStatsMapper, eventStats, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        eventStatsMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        eventStatsMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(eventStatsMapper, query, generateSelectFields(EventStats.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public EventStats queryOne(List<QueryRule> rules) {
        return queryOne(eventStatsMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(EventStats.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), EventStats.class);
    }
    public int countData(DataQuery query) {
        return countData(eventStatsMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(EventStats.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(eventStatsMapper, query, addAlias(TABLE_NAME, "A"));
    }
    /**
     * 字段field上是否存在值value，id为id的记录除外（可以判断数据库中某个key是否存在的业务）
     *
     * @param excludeId 排除的id
     * @param fieldName
     * @param value
     * @return
     */
    public boolean isExist(String excludeId, String fieldName, String value) {
        if (StringUtils.isBlank(excludeId)) {
            excludeId = FarmUUID.getUUID32();
        }
        int n = eventStatsMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<EventStats> find(List<QueryRule> rules) {
        return eventStatsMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<EventStats> findSubNodes(String id) {
        return eventStatsMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<EventStats> findByParentId(String parentId) {
        return eventStatsMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
