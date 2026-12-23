package org.farm2.social.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.social.domain.SocialShare;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**链接分享 
 * @author cbtg自动生成  2025-4-22 14:57:29 
 */
@Repository
public class SocialShareDao extends SuperDao {
    @Autowired
    private SocialShareMapper socialShareMapper;
    private static String TABLE_NAME = "SOCIAL_SHARE";
    private static String PRIMARY_KEY = "ID";


    public SocialShare findById(String id) {
        return socialShareMapper.findById(TABLE_NAME, id);
    }

    public List<SocialShare> findAll() {
        return socialShareMapper.findAll(TABLE_NAME);
    }

    public void insert(SocialShare socialShare) {
        insert(socialShareMapper, socialShare, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SocialShare socialShare) {
        update(socialShareMapper, socialShare, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        socialShareMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        socialShareMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(socialShareMapper, query, generateSelectFields(SocialShare.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public SocialShare queryOne(List<QueryRule> rules) {
        return queryOne(socialShareMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SocialShare.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SocialShare.class);
    }
    public int countData(DataQuery query) {
        return countData(socialShareMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SocialShare.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(socialShareMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = socialShareMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<SocialShare> find(List<QueryRule> rules) {
        return socialShareMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<SocialShare> findSubNodes(String id) {
        return socialShareMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<SocialShare> findByParentId(String parentId) {
        return socialShareMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
