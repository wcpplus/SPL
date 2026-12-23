package org.farm2.aiflow.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.aiflow.domain.AiflowChunkInfo;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 素材切片信息
 *
 * @author cbtg自动生成  2026-3-6 11:56:23
 */
@Repository
public class AiflowChunkInfoDao extends SuperDao {
    @Autowired
    private AiflowChunkInfoMapper aiflowChunkInfoMapper;
    private static String TABLE_NAME = "AIFLOW_CHUNK_INFO";
    private static String PRIMARY_KEY = "ID";

    public AiflowChunkInfo findById(String id) {
        return aiflowChunkInfoMapper.findById(TABLE_NAME, id);
    }

    public List<AiflowChunkInfo> findAll() {
        return aiflowChunkInfoMapper.findAll(TABLE_NAME);
    }

    public void insert(AiflowChunkInfo aiflowChunkInfo) {
        insert(aiflowChunkInfoMapper, aiflowChunkInfo, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(AiflowChunkInfo aiflowChunkInfo) {
        update(aiflowChunkInfoMapper, aiflowChunkInfo, TABLE_NAME, PRIMARY_KEY);
    }

    public void deleteById(String id) {
        aiflowChunkInfoMapper.deleteById(TABLE_NAME, id);
    }

    public void delete(List<QueryRule> rules) {
        aiflowChunkInfoMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(aiflowChunkInfoMapper, query, generateSelectFields(AiflowChunkInfo.class, "A").ignore("PASSWORD").ignore("EMBEDDING").ignore("CHUNKTEXT").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public AiflowChunkInfo queryOne(List<QueryRule> rules) {
        return queryOne(aiflowChunkInfoMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(AiflowChunkInfo.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), AiflowChunkInfo.class);
    }

    public int countData(DataQuery query) {
        return countData(aiflowChunkInfoMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(AiflowChunkInfo.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(aiflowChunkInfoMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = aiflowChunkInfoMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }

    public List<AiflowChunkInfo> find(List<QueryRule> rules) {
        return aiflowChunkInfoMapper.find(TABLE_NAME, rules);
    }

    /**
     * 已生成嵌入的切片中使用的最大向量维度；无数据时返回 0。
     * 用于 ES RAG 索引建索引时确定 dense_vector.dims。
     */
    public int maxEmbsize() {
        Integer v = aiflowChunkInfoMapper.selectMaxEmbsize();
        return v == null ? 0 : v;
    }

}
