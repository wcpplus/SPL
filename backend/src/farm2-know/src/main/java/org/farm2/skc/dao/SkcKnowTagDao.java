package org.farm2.skc.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.skc.domain.SkcKnowTag;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**知识标签 
 * @author cbtg自动生成  2025-2-11 15:16:30 
 */
@Repository
public class SkcKnowTagDao extends SuperDao {
    @Autowired
    private SkcKnowTagMapper skcKnowTagMapper;
    private static String TABLE_NAME = "SKC_KNOW_TAG";
    private static String PRIMARY_KEY = "ID";


    public SkcKnowTag findById(String id) {
        return skcKnowTagMapper.findById(TABLE_NAME, id);
    }

    public List<SkcKnowTag> findAll() {
        return skcKnowTagMapper.findAll(TABLE_NAME);
    }

    public void insert(SkcKnowTag skcKnowTag) {
        insert(skcKnowTagMapper, skcKnowTag, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SkcKnowTag skcKnowTag) {
        update(skcKnowTagMapper, skcKnowTag, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        skcKnowTagMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        skcKnowTagMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(skcKnowTagMapper, query, generateSelectFields(SkcKnowTag.class, "A").ignore("PASSWORD").getTitles() + ",B.TITLE as KNOWTITLE", addAlias(TABLE_NAME, "A") + " left join SKC_KNOW B on b.ID=A.KNOWID");
    }

    public SkcKnowTag queryOne(List<QueryRule> rules) {
        return queryOne(skcKnowTagMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SkcKnowTag.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SkcKnowTag.class);
    }
    public int countData(DataQuery query) {
        return countData(skcKnowTagMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SkcKnowTag.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(skcKnowTagMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = skcKnowTagMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<SkcKnowTag> find(List<QueryRule> rules) {
        return skcKnowTagMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<SkcKnowTag> findSubNodes(String id) {
        return skcKnowTagMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<SkcKnowTag> findByParentId(String parentId) {
        return skcKnowTagMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
