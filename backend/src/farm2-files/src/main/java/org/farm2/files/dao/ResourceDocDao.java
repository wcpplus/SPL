package org.farm2.files.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.files.domain.ResourceDoc;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**富文档 
 * @author cbtg自动生成  2026-1-23 15:12:38 
 */
@Repository
public class ResourceDocDao extends SuperDao {
    @Autowired
    private ResourceDocMapper resourceDocMapper;
    private static String TABLE_NAME = "FARM2_RESOURCE_DOC";
    private static String PRIMARY_KEY = "ID";


    public ResourceDoc findById(String id) {
        return resourceDocMapper.findById(TABLE_NAME, id);
    }

    public List<ResourceDoc> findAll() {
        return resourceDocMapper.findAll(TABLE_NAME);
    }

    public void insert(ResourceDoc resourceDoc) {
        insert(resourceDocMapper, resourceDoc, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(ResourceDoc resourceDoc) {
        update(resourceDocMapper, resourceDoc, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        resourceDocMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        resourceDocMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(resourceDocMapper, query, generateSelectFields(ResourceDoc.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public ResourceDoc queryOne(List<QueryRule> rules) {
        return queryOne(resourceDocMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(ResourceDoc.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), ResourceDoc.class);
    }
    public int countData(DataQuery query) {
        return countData(resourceDocMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(ResourceDoc.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(resourceDocMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = resourceDocMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<ResourceDoc> find(List<QueryRule> rules) {
        return resourceDocMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<ResourceDoc> findSubNodes(String id) {
        return resourceDocMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<ResourceDoc> findByParentId(String parentId) {
        return resourceDocMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
