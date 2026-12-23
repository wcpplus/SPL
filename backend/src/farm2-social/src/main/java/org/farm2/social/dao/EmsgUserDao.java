package org.farm2.social.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.social.domain.EmsgUser;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**事件消息接收人 
 * @author cbtg自动生成  2026-5-12 21:37:28 
 */
@Repository
public class EmsgUserDao extends SuperDao {
    @Autowired
    private EmsgUserMapper emsgUserMapper;
    private static String TABLE_NAME = "USER_EMSG_USER";
    private static String PRIMARY_KEY = "ID";


    public EmsgUser findById(String id) {
        return emsgUserMapper.findById(TABLE_NAME, id);
    }

    public List<EmsgUser> findAll() {
        return emsgUserMapper.findAll(TABLE_NAME);
    }

    public void insert(EmsgUser emsgUser) {
        insert(emsgUserMapper, emsgUser, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(EmsgUser emsgUser) {
        update(emsgUserMapper, emsgUser, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        emsgUserMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        emsgUserMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(emsgUserMapper, query, generateSelectFields(EmsgUser.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public EmsgUser queryOne(List<QueryRule> rules) {
        return queryOne(emsgUserMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(EmsgUser.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), EmsgUser.class);
    }
    public int countData(DataQuery query) {
        return countData(emsgUserMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(EmsgUser.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(emsgUserMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = emsgUserMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<EmsgUser> find(List<QueryRule> rules) {
        return emsgUserMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<EmsgUser> findSubNodes(String id) {
        return emsgUserMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<EmsgUser> findByParentId(String parentId) {
        return emsgUserMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
