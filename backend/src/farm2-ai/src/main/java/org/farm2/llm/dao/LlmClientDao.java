package org.farm2.llm.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.llm.domain.LlmClient;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**大模型接口 
 * @author cbtg自动生成  2025-2-13 22:00:30 
 */
@Repository
public class LlmClientDao extends SuperDao {
    @Autowired
    private LlmClientMapper llmClientMapper;
    private static String TABLE_NAME = "FARM2_LLM_CLIENT";
    private static String PRIMARY_KEY = "ID";

    public LlmClient findById(String id) {
        return llmClientMapper.findById(TABLE_NAME, id);
    }

    public List<LlmClient> findAll() {
        return llmClientMapper.findAll(TABLE_NAME);
    }

    public void insert(LlmClient llmClient) {
        insert(llmClientMapper, llmClient, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(LlmClient llmClient) {
        update(llmClientMapper, llmClient, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        llmClientMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        llmClientMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(llmClientMapper, query, generateSelectFields(LlmClient.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public LlmClient queryOne(List<QueryRule> rules) {
        return queryOne(llmClientMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(LlmClient.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), LlmClient.class);
    }
    public int countData(DataQuery query) {
        return countData(llmClientMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(LlmClient.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(llmClientMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = llmClientMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<LlmClient> find(List<QueryRule> rules) {
        return llmClientMapper.find(TABLE_NAME, rules);
    }
    
    
}
