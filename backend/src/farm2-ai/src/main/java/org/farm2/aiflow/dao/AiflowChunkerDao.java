package org.farm2.aiflow.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.aiflow.domain.AiflowChunker;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**素材切片器 
 * @author cbtg自动生成  2026-3-4 17:37:36 
 */
@Repository
public class AiflowChunkerDao extends SuperDao {
    @Autowired
    private AiflowChunkerMapper aiflowChunkerMapper;
    private static String TABLE_NAME = "AIFLOW_CHUNKER";
    private static String PRIMARY_KEY = "ID";

    public AiflowChunker findById(String id) {
        return aiflowChunkerMapper.findById(TABLE_NAME, id);
    }

    public List<AiflowChunker> findAll() {
        return aiflowChunkerMapper.findAll(TABLE_NAME);
    }

    public void insert(AiflowChunker aiflowChunker) {
        insert(aiflowChunkerMapper, aiflowChunker, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(AiflowChunker aiflowChunker) {
        update(aiflowChunkerMapper, aiflowChunker, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        aiflowChunkerMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        aiflowChunkerMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(aiflowChunkerMapper, query, generateSelectFields(AiflowChunker.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public AiflowChunker queryOne(List<QueryRule> rules) {
        return queryOne(aiflowChunkerMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(AiflowChunker.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), AiflowChunker.class);
    }
    public int countData(DataQuery query) {
        return countData(aiflowChunkerMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(AiflowChunker.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(aiflowChunkerMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = aiflowChunkerMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<AiflowChunker> find(List<QueryRule> rules) {
        return aiflowChunkerMapper.find(TABLE_NAME, rules);
    }
    
    
}
