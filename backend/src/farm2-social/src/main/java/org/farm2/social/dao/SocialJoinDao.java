package org.farm2.social.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.social.domain.SocialJoin;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.farm2.tools.db.commons.SqlRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**用户收藏 
 * @author cbtg自动生成  2025-4-24 10:15:10 
 */
@Repository
public class SocialJoinDao extends SuperDao {
    @Autowired
    private SocialJoinMapper socialJoinMapper;
    private static String TABLE_NAME = "SOCIAL_JOIN";
    private static String PRIMARY_KEY = "ID";


    public SocialJoin findById(String id) {
        return socialJoinMapper.findById(TABLE_NAME, id);
    }

    public List<SocialJoin> findAll() {
        return socialJoinMapper.findAll(TABLE_NAME);
    }

    public void insert(SocialJoin socialJoin) {
        insert(socialJoinMapper, socialJoin, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SocialJoin socialJoin) {
        update(socialJoinMapper, socialJoin, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        socialJoinMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        socialJoinMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(socialJoinMapper, query, generateSelectFields(SocialJoin.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public SocialJoin queryOne(List<QueryRule> rules) {
        return queryOne(socialJoinMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SocialJoin.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SocialJoin.class);
    }
    public int countData(DataQuery query) {
        return countData(socialJoinMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SocialJoin.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(socialJoinMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = socialJoinMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<SocialJoin> find(List<QueryRule> rules) {
        return socialJoinMapper.find(TABLE_NAME, rules);
    }

    public DataResult searchJoinKnow(DataQuery dataQuery) {
        dataQuery.addRule(new SqlRule(" and a.APPMODEL = 'KNOW' "));
        return queryData(socialJoinMapper, dataQuery, "A.CTIME JOINTIME,c.TITLE AS TITLE,A.APPID as APPID, c.id AS ID, c.ETIME AS ETIME, c.CUSERKEY AS CUSERKEY"
                , " SOCIAL_JOIN A LEFT JOIN SKC_KNOW C ON A.APPID = C.ID ");
    }

    public DataResult searchJoinTag(DataQuery dataQuery) {
        dataQuery.addRule(new SqlRule(" and a.APPMODEL = 'TAG' "));
        dataQuery.addRule(new SqlRule(" and c.TAGKEY is not null "));
        return queryData(socialJoinMapper, dataQuery, "c.NAME AS TITLE, c.TAGKEY AS ID, c.ETIME AS ETIME, c.CUSERKEY AS CUSERKEY"
                , " social_join a LEFT JOIN SKC_TAG c on a.APPID = c.TAGKEY ");
    }


    /**[tree：树形结构使用]
    public List<SocialJoin> findSubNodes(String id) {
        return socialJoinMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<SocialJoin> findByParentId(String parentId) {
        return socialJoinMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
