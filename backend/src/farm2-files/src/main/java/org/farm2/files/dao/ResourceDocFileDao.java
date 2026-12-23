package org.farm2.files.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.files.domain.ResourceDocFile;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**富文档附件 
 * @author cbtg自动生成  2026-1-23 15:12:29 
 */
@Repository
public class ResourceDocFileDao extends SuperDao {
    @Autowired
    private ResourceDocFileMapper resourceDocFileMapper;
    private static String TABLE_NAME = "FARM2_RESOURCE_DOCFILE";
    private static String PRIMARY_KEY = "ID";


    public ResourceDocFile findById(String id) {
        return resourceDocFileMapper.findById(TABLE_NAME, id);
    }

    public List<ResourceDocFile> findAll() {
        return resourceDocFileMapper.findAll(TABLE_NAME);
    }

    public void insert(ResourceDocFile resourceDocFile) {
        insert(resourceDocFileMapper, resourceDocFile, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(ResourceDocFile resourceDocFile) {
        update(resourceDocFileMapper, resourceDocFile, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        resourceDocFileMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        resourceDocFileMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(resourceDocFileMapper, query, generateSelectFields(ResourceDocFile.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public ResourceDocFile queryOne(List<QueryRule> rules) {
        return queryOne(resourceDocFileMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(ResourceDocFile.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), ResourceDocFile.class);
    }
    public int countData(DataQuery query) {
        return countData(resourceDocFileMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(ResourceDocFile.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(resourceDocFileMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = resourceDocFileMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<ResourceDocFile> find(List<QueryRule> rules) {
        return resourceDocFileMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<ResourceDocFile> findSubNodes(String id) {
        return resourceDocFileMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<ResourceDocFile> findByParentId(String parentId) {
        return resourceDocFileMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
