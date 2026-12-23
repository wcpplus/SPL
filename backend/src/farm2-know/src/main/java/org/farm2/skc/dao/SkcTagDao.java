package org.farm2.skc.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.base.db.SuperDao;
import org.farm2.skc.domain.SkcTag;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**系统标签 
 * @author cbtg自动生成  2025-2-11 15:32:01 
 */
@Repository
public class SkcTagDao extends SuperDao {
    @Autowired
    private SkcTagMapper skcTagMapper;
    private static String TABLE_NAME = "SKC_TAG";
    private static String PRIMARY_KEY = "ID";
    @Autowired
    private FarmParameter farmParameter;

    public SkcTag findById(String id) {
        return skcTagMapper.findById(TABLE_NAME, id);
    }

    public List<SkcTag> findAll() {
        return skcTagMapper.findAll(TABLE_NAME);
    }

    public void insert(SkcTag skcTag) {
        if (farmParameter.getIntParameter("farm2.config.data.tag.size") < countData(DataQuery.getInstance())) {
            throw new RuntimeException("标签数量超过限制:" + farmParameter.getIntParameter("farm2.config.data.tag.size"));
        }
        insert(skcTagMapper, skcTag, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SkcTag skcTag) {
        update(skcTagMapper, skcTag, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        skcTagMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        skcTagMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(skcTagMapper, query, generateSelectFields(SkcTag.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public SkcTag queryOne(List<QueryRule> rules) {
        return queryOne(skcTagMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SkcTag.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SkcTag.class);
    }
    public int countData(DataQuery query) {
        return countData(skcTagMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SkcTag.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(skcTagMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = skcTagMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<SkcTag> find(List<QueryRule> rules) {
        return skcTagMapper.find(TABLE_NAME, rules);
    }

    public SkcTag findByKey(String tagkey) {
        return skcTagMapper.findByKey(TABLE_NAME, tagkey);
    }


    /**[tree：树形结构使用]
    public List<SkcTag> findSubNodes(String id) {
        return skcTagMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<SkcTag> findByParentId(String parentId) {
        return skcTagMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
