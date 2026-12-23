package org.farm2.social.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.social.domain.SocialInfo;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**社交属性信息 
 * @author cbtg自动生成  2025-4-21 11:00:49 
 */
@Repository
public class SocialInfoDao extends SuperDao {
    @Autowired
    private SocialInfoMapper socialInfoMapper;
    private static String TABLE_NAME = "SOCIAL_INFO";
    private static String PRIMARY_KEY = "ID";


    public SocialInfo findById(String id) {
        return socialInfoMapper.findById(TABLE_NAME, id);
    }

    public List<SocialInfo> findAll() {
        return socialInfoMapper.findAll(TABLE_NAME);
    }

    public void insert(SocialInfo socialInfo) {
        insert(socialInfoMapper, socialInfo, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SocialInfo socialInfo) {
        update(socialInfoMapper, socialInfo, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        socialInfoMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        socialInfoMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(socialInfoMapper, query, generateSelectFields(SocialInfo.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public SocialInfo queryOne(List<QueryRule> rules) {
        return queryOne(socialInfoMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SocialInfo.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SocialInfo.class);
    }
    public int countData(DataQuery query) {
        return countData(socialInfoMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SocialInfo.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(socialInfoMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = socialInfoMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<SocialInfo> find(List<QueryRule> rules) {
        return socialInfoMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<SocialInfo> findSubNodes(String id) {
        return socialInfoMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<SocialInfo> findByParentId(String parentId) {
        return socialInfoMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
