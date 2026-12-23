package org.farm2.auth.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.auth.domain.AuthRoleRtype;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**角色类别关系 
 * @author cbtg自动生成  2025-10-29 11:56:43 
 */
@Repository
public class AuthRoleRtypeDao extends SuperDao {
    @Autowired
    private AuthRoleRtypeMapper authRoleRtypeMapper;
    private static String TABLE_NAME = "FARM2_AUTH_ROLE_RTYPE";
    private static String PRIMARY_KEY = "ID";


    public AuthRoleRtype findById(String id) {
        return authRoleRtypeMapper.findById(TABLE_NAME, id);
    }

    public List<AuthRoleRtype> findAll() {
        return authRoleRtypeMapper.findAll(TABLE_NAME);
    }

    public void insert(AuthRoleRtype authRoleRtype) {
        insert(authRoleRtypeMapper, authRoleRtype, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(AuthRoleRtype authRoleRtype) {
        update(authRoleRtypeMapper, authRoleRtype, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        authRoleRtypeMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        authRoleRtypeMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(authRoleRtypeMapper, query, generateSelectFields(AuthRoleRtype.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public AuthRoleRtype queryOne(List<QueryRule> rules) {
        return queryOne(authRoleRtypeMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(AuthRoleRtype.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), AuthRoleRtype.class);
    }
    public int countData(DataQuery query) {
        return countData(authRoleRtypeMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(AuthRoleRtype.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(authRoleRtypeMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = authRoleRtypeMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }
    
    
    public List<AuthRoleRtype> find(List<QueryRule> rules) {
        return authRoleRtypeMapper.find(TABLE_NAME, rules);
    }
    
    
    /**[tree：树形结构使用]
    public List<AuthRoleRtype> findSubNodes(String id) {
        return authRoleRtypeMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<AuthRoleRtype> findByParentId(String parentId) {
        return authRoleRtypeMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
