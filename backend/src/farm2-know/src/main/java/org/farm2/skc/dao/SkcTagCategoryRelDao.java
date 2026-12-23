package org.farm2.skc.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.skc.domain.SkcTagCategoryRel;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**标签类别多对多 
 * @author cbtg自动生成  2025-9-4 19:18:19 
 */
@Repository
public class SkcTagCategoryRelDao extends SuperDao {
    @Autowired
    private SkcTagCategoryRelMapper skcTagCategoryRelMapper;
    private static String TABLE_NAME = "SKC_TAG_CATEGORY_REL";
    private static String PRIMARY_KEY = "ID";


    public SkcTagCategoryRel findById(String id) {
        return skcTagCategoryRelMapper.findById(TABLE_NAME, id);
    }

    public List<SkcTagCategoryRel> findAll() {
        return skcTagCategoryRelMapper.findAll(TABLE_NAME);
    }

    public void insert(SkcTagCategoryRel skcTagCategoryRel) {
        insert(skcTagCategoryRelMapper, skcTagCategoryRel, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SkcTagCategoryRel skcTagCategoryRel) {
        update(skcTagCategoryRelMapper, skcTagCategoryRel, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        skcTagCategoryRelMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        skcTagCategoryRelMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(skcTagCategoryRelMapper, query, generateSelectFields(SkcTagCategoryRel.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public SkcTagCategoryRel queryOne(List<QueryRule> rules) {
        return queryOne(skcTagCategoryRelMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SkcTagCategoryRel.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SkcTagCategoryRel.class);
    }
    public int countData(DataQuery query) {
        return countData(skcTagCategoryRelMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SkcTagCategoryRel.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(skcTagCategoryRelMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = skcTagCategoryRelMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<SkcTagCategoryRel> find(List<QueryRule> rules) {
        return skcTagCategoryRelMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<SkcTagCategoryRel> findSubNodes(String id) {
        return skcTagCategoryRelMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<SkcTagCategoryRel> findByParentId(String parentId) {
        return skcTagCategoryRelMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
