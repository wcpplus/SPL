package org.farm2.auth.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.auth.domain.UserRole;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**用户角色 
 * @author cbtg自动生成  2025-1-7 12:31:51 
 */
@Repository
public class UserRoleDao extends SuperDao {
    @Autowired
    private UserRoleMapper userRoleMapper;
    private static String TABLE_NAME = "FARM2_AUTH_USERROLE";
    private static String PRIMARY_KEY = "ID";

    public List<UserRole> find(List<QueryRule> rules) {
        return userRoleMapper.find(TABLE_NAME, rules);
    }

    /** 按用户物理删除全部角色绑定（清理HR数据用，绕过逻辑删约定） */
    public void deleteByUserkey(String userkey) {
        userRoleMapper.delete(TABLE_NAME,
                DBRuleList.getInstance().add(new DBRule("USERKEY", userkey, "=")).toList());
    }
    public UserRole findById(String id) {
        return userRoleMapper.findById(TABLE_NAME, id);
    }

    public List<UserRole> findAll() {
        return userRoleMapper.findAll(TABLE_NAME);
    }

    public void insert(UserRole userRole) {
        insert(userRoleMapper, userRole, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(UserRole userRole) {
        update(userRoleMapper, userRole, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        userRoleMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        userRoleMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(userRoleMapper, query, generateSelectFields(UserRole.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public DataResult queryRoleUserData(DataQuery query) {
        return queryData(userRoleMapper, query, generateSelectFields(UserRole.class, "A")
                        .ignore("PASSWORD")//
                        .getTitles() + ",B.NAME AS USERNAME", //
                addAlias(TABLE_NAME, "A") + " LEFT JOIN FARM2_LOCAL_USER B ON A.USERKEY=B.LOGINNAME");
    }

    public UserRole queryOne(List<QueryRule> rules) {
        return queryOne(userRoleMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(UserRole.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), UserRole.class);
    }
    public int countData(DataQuery query) {
        return countData(userRoleMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = userRoleMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }

    public List<String> findRoleIdsByUserKey(String loginname) {
        return userRoleMapper.findRoleIdsByUserKey(TABLE_NAME, loginname);
    }

    /** 查用户角色 KEYID（业务标识；流程发起范围角色匹配用——SCOPEKEYS 存 KEYID，而非角色 UUID） */
    public List<String> findRoleKeyidsByUserKey(String loginname) {
        return userRoleMapper.findRoleKeyidsByUserKey(TABLE_NAME, loginname);
    }

    /** 反查一批角色下的用户登录名（去重；工作流 ROLE 规则用） */
    public List<String> findUserkeysByRoleIds(java.util.Collection<String> roleIds) {
        return userRoleMapper.findUserkeysByRoleIds(TABLE_NAME, roleIds);
    }
    /**[tree：树形结构使用]
    public List<UserRole> findSubNodes(String id) {
        return userRoleMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
    }
    */
    /**[tree：树形结构使用]
    public List<UserRole> findByParentId(String parentId) {
        return userRoleMapper.findByParentId(TABLE_NAME, parentId);
    }
     */
}
