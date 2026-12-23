package org.farm2.skc.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.skc.domain.SkcTypeTag;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**分类标签 
 * @author cbtg自动生成  2025-4-1 11:25:35 
 */
@Repository
public class SkcTypeTagDao extends SuperDao {
    @Autowired
    private SkcTypeTagMapper skcTypeTagMapper;
    private static String TABLE_NAME = "SKC_TYPE_TAG";
    private static String PRIMARY_KEY = "ID";


    public SkcTypeTag findById(String id) {
        return skcTypeTagMapper.findById(TABLE_NAME, id);
    }

    public List<SkcTypeTag> findAll() {
        return skcTypeTagMapper.findAll(TABLE_NAME);
    }

    public void insert(SkcTypeTag skcTypeTag) {
        insert(skcTypeTagMapper, skcTypeTag, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SkcTypeTag skcTypeTag) {
        update(skcTypeTagMapper, skcTypeTag, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        skcTypeTagMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        skcTypeTagMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(skcTypeTagMapper, query, generateSelectFields(SkcTypeTag.class, "A").ignore("PASSWORD").getTitles()+",B.TAGKEY AS TAGKEY,B.NAME AS TAGNAME,C.NAME AS TYPENAME,C.ID as TYPEID", addAlias(TABLE_NAME, "A")+" left join SKC_TAG B on B.ID=A.TAGID" +" left join SKC_TYPE C on C.ID=A.TYPEID");
    }

    public SkcTypeTag queryOne(List<QueryRule> rules) {
        return queryOne(skcTypeTagMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SkcTypeTag.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SkcTypeTag.class);
    }
    public int countData(DataQuery query) {
        return countData(skcTypeTagMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SkcTypeTag.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(skcTypeTagMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = skcTypeTagMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<SkcTypeTag> find(List<QueryRule> rules) {
        return skcTypeTagMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<SkcTypeTag> findSubNodes(String id) {
        return skcTypeTagMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<SkcTypeTag> findByParentId(String parentId) {
        return skcTypeTagMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
