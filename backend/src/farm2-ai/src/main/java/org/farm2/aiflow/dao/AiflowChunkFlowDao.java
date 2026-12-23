package org.farm2.aiflow.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.aiflow.domain.AiflowChunkFlow;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**分块策略 
 * @author cbtg自动生成  2026-3-8 11:38:09 
 */
@Repository
public class AiflowChunkFlowDao extends SuperDao {
    @Autowired
    private AiflowChunkFlowMapper aiflowChunkFlowMapper;
    private static String TABLE_NAME = "AIFLOW_CHUNK_FLOW";
    private static String PRIMARY_KEY = "ID";

    public AiflowChunkFlow findById(String id) {
        return aiflowChunkFlowMapper.findById(TABLE_NAME, id);
    }

    public List<AiflowChunkFlow> findAll() {
        return aiflowChunkFlowMapper.findAll(TABLE_NAME);
    }

    public void insert(AiflowChunkFlow aiflowChunkFlow) {
        insert(aiflowChunkFlowMapper, aiflowChunkFlow, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(AiflowChunkFlow aiflowChunkFlow) {
        update(aiflowChunkFlowMapper, aiflowChunkFlow, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        aiflowChunkFlowMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        aiflowChunkFlowMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(aiflowChunkFlowMapper, query, generateSelectFields(AiflowChunkFlow.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public AiflowChunkFlow queryOne(List<QueryRule> rules) {
        return queryOne(aiflowChunkFlowMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(AiflowChunkFlow.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), AiflowChunkFlow.class);
    }
    public int countData(DataQuery query) {
        return countData(aiflowChunkFlowMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(AiflowChunkFlow.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(aiflowChunkFlowMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = aiflowChunkFlowMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<AiflowChunkFlow> find(List<QueryRule> rules) {
        return aiflowChunkFlowMapper.find(TABLE_NAME, rules);
    }
    
    
}
