package org.farm2.auth.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.auth.domain.AuthRtype;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**角色类别 
 * @author cbtg自动生成  2025-10-29 11:55:20 
 */
@Repository
public class AuthRtypeDao extends SuperDao {
    @Autowired
    private AuthRtypeMapper authRtypeMapper;
    private static String TABLE_NAME = "FARM2_AUTH_RTYPE";
    private static String PRIMARY_KEY = "ID";


    public AuthRtype findById(String id) {
        return authRtypeMapper.findById(TABLE_NAME, id);
    }

    public List<AuthRtype> findAll() {
        return authRtypeMapper.findAll(TABLE_NAME);
    }

    public void insert(AuthRtype authRtype) {
        insert(authRtypeMapper, authRtype, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(AuthRtype authRtype) {
        update(authRtypeMapper, authRtype, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        authRtypeMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        authRtypeMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(authRtypeMapper, query, generateSelectFields(AuthRtype.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public AuthRtype queryOne(List<QueryRule> rules) {
        return queryOne(authRtypeMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(AuthRtype.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), AuthRtype.class);
    }
    public int countData(DataQuery query) {
        return countData(authRtypeMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(AuthRtype.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(authRtypeMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = authRtypeMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<AuthRtype> find(List<QueryRule> rules) {
        return authRtypeMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<AuthRtype> findSubNodes(String id) {
        return authRtypeMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<AuthRtype> findByParentId(String parentId) {
        return authRtypeMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
