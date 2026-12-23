package org.farm2.aiflow.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.aiflow.domain.AiflowAppComponent;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**智能组件 
 * @author cbtg自动生成  2026-3-9 12:11:46 
 */
@Repository
public class AiflowAppComponentDao extends SuperDao {
    @Autowired
    private AiflowAppComponentMapper aiflowAppComponentMapper;
    private static String TABLE_NAME = "AIFLOW_APP_COMPONENT";
    private static String PRIMARY_KEY = "ID";

    public AiflowAppComponent findById(String id) {
        return aiflowAppComponentMapper.findById(TABLE_NAME, id);
    }

    public List<AiflowAppComponent> findAll() {
        return aiflowAppComponentMapper.findAll(TABLE_NAME);
    }

    public void insert(AiflowAppComponent aiflowAppComponent) {
        insert(aiflowAppComponentMapper, aiflowAppComponent, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(AiflowAppComponent aiflowAppComponent) {
        update(aiflowAppComponentMapper, aiflowAppComponent, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        aiflowAppComponentMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        aiflowAppComponentMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(aiflowAppComponentMapper, query, generateSelectFields(AiflowAppComponent.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public AiflowAppComponent queryOne(List<QueryRule> rules) {
        return queryOne(aiflowAppComponentMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(AiflowAppComponent.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), AiflowAppComponent.class);
    }
    public int countData(DataQuery query) {
        return countData(aiflowAppComponentMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(AiflowAppComponent.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(aiflowAppComponentMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = aiflowAppComponentMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<AiflowAppComponent> find(List<QueryRule> rules) {
        return aiflowAppComponentMapper.find(TABLE_NAME, rules);
    }
    
    
}
