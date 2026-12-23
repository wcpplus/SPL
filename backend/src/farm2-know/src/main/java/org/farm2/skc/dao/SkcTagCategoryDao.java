package org.farm2.skc.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.skc.domain.SkcTagCategory;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**标签类别 
 * @author cbtg自动生成  2025-9-4 19:15:40 
 */
@Repository
public class SkcTagCategoryDao extends SuperDao {
    @Autowired
    private SkcTagCategoryMapper skcTagCategoryMapper;
    private static String TABLE_NAME = "SKC_TAG_CATEGORY";
    private static String PRIMARY_KEY = "ID";


    public SkcTagCategory findById(String id) {
        return skcTagCategoryMapper.findById(TABLE_NAME, id);
    }

    public List<SkcTagCategory> findAll() {
        return skcTagCategoryMapper.findAll(TABLE_NAME);
    }

    public void insert(SkcTagCategory skcTagCategory) {
        insert(skcTagCategoryMapper, skcTagCategory, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SkcTagCategory skcTagCategory) {
        update(skcTagCategoryMapper, skcTagCategory, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        skcTagCategoryMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        skcTagCategoryMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(skcTagCategoryMapper, query, generateSelectFields(SkcTagCategory.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public SkcTagCategory queryOne(List<QueryRule> rules) {
        return queryOne(skcTagCategoryMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SkcTagCategory.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SkcTagCategory.class);
    }
    public int countData(DataQuery query) {
        return countData(skcTagCategoryMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SkcTagCategory.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(skcTagCategoryMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = skcTagCategoryMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<SkcTagCategory> find(List<QueryRule> rules) {
        return skcTagCategoryMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<SkcTagCategory> findSubNodes(String id) {
        return skcTagCategoryMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<SkcTagCategory> findByParentId(String parentId) {
        return skcTagCategoryMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
