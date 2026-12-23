package org.farm2.llm.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.llm.domain.LlmClientRole;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**模型角色 
 * @author cbtg自动生成  2025-3-5 11:20:07 
 */
@Repository
public class LlmClientRoleDao extends SuperDao {
    @Autowired
    private LlmClientRoleMapper llmClientRoleMapper;
    private static String TABLE_NAME = "FARM2_LLM_CLIENT_ROLE";
    private static String PRIMARY_KEY = "ID";

    public LlmClientRole findById(String id) {
        return llmClientRoleMapper.findById(TABLE_NAME, id);
    }

    public List<LlmClientRole> findAll() {
        return llmClientRoleMapper.findAll(TABLE_NAME);
    }

    public void insert(LlmClientRole llmClientRole) {
        insert(llmClientRoleMapper, llmClientRole, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(LlmClientRole llmClientRole) {
        update(llmClientRoleMapper, llmClientRole, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        llmClientRoleMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        llmClientRoleMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(llmClientRoleMapper, query, generateSelectFields(LlmClientRole.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public LlmClientRole queryOne(List<QueryRule> rules) {
        return queryOne(llmClientRoleMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(LlmClientRole.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), LlmClientRole.class);
    }
    public int countData(DataQuery query) {
        return countData(llmClientRoleMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(LlmClientRole.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(llmClientRoleMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = llmClientRoleMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<LlmClientRole> find(List<QueryRule> rules) {
        return llmClientRoleMapper.find(TABLE_NAME, rules);
    }
    
    
}
