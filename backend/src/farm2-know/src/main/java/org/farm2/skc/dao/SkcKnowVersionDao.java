package org.farm2.skc.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.skc.domain.SkcKnowVersion;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**知识版本 
 * @author cbtg自动生成  2025-2-4 12:17:07 
 */
@Repository
public class SkcKnowVersionDao extends SuperDao {
    @Autowired
    private SkcKnowVersionMapper skcKnowVersionMapper;
    private static String TABLE_NAME = "SKC_KNOW_VERSION";
    private static String PRIMARY_KEY = "ID";


    public SkcKnowVersion findById(String id) {
        return skcKnowVersionMapper.findById(TABLE_NAME, id);
    }

    public List<SkcKnowVersion> findAll() {
        return skcKnowVersionMapper.findAll(TABLE_NAME);
    }

    public void insert(SkcKnowVersion skcKnowVersion) {
        insert(skcKnowVersionMapper, skcKnowVersion, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SkcKnowVersion skcKnowVersion) {
        update(skcKnowVersionMapper, skcKnowVersion, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        skcKnowVersionMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        skcKnowVersionMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(skcKnowVersionMapper, query, generateSelectFields(SkcKnowVersion.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public SkcKnowVersion queryOne(List<QueryRule> rules) {
        return queryOne(skcKnowVersionMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SkcKnowVersion.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SkcKnowVersion.class);
    }
    public int countData(DataQuery query) {
        return countData(skcKnowVersionMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SkcKnowVersion.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(skcKnowVersionMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = skcKnowVersionMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<SkcKnowVersion> find(List<QueryRule> rules) {
        return skcKnowVersionMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<SkcKnowVersion> findSubNodes(String id) {
        return skcKnowVersionMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<SkcKnowVersion> findByParentId(String parentId) {
        return skcKnowVersionMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
