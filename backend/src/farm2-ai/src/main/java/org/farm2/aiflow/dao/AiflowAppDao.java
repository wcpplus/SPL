package org.farm2.aiflow.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**智能应用 
 * @author cbtg自动生成  2026-3-7 11:49:06 
 */
@Repository
public class AiflowAppDao extends SuperDao {
    @Autowired
    private AiflowAppMapper aiflowAppMapper;
    private static String TABLE_NAME = "AIFLOW_APP";
    private static String PRIMARY_KEY = "ID";

    public AiflowApp findById(String id) {
        return aiflowAppMapper.findById(TABLE_NAME, id);
    }

    public List<AiflowApp> findAll() {
        return aiflowAppMapper.findAll(TABLE_NAME);
    }

    public void insert(AiflowApp aiflowApp) {
        insert(aiflowAppMapper, aiflowApp, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(AiflowApp aiflowApp) {
        update(aiflowAppMapper, aiflowApp, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        aiflowAppMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        aiflowAppMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(aiflowAppMapper, query, generateSelectFields(AiflowApp.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public AiflowApp queryOne(List<QueryRule> rules) {
        return queryOne(aiflowAppMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(AiflowApp.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), AiflowApp.class);
    }
    public int countData(DataQuery query) {
        return countData(aiflowAppMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(AiflowApp.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(aiflowAppMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = aiflowAppMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<AiflowApp> find(List<QueryRule> rules) {
        return aiflowAppMapper.find(TABLE_NAME, rules);
    }
    
    
}
