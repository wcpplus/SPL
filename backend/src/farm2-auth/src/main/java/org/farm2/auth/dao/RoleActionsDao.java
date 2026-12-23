package org.farm2.auth.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.auth.domain.RoleActions;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

/**
 * 角色权限
 *
 * @author cbtg自动生成  2025-1-7 10:07:59
 */
@Repository
public class RoleActionsDao extends SuperDao {
    @Autowired
    private RoleActionsMapper roleActionsMapper;
    private static String TABLE_NAME = "FARM2_AUTH_ROLEACTION";
    private static String PRIMARY_KEY = "ID";


    public RoleActions findById(String id) {
        return roleActionsMapper.findById(TABLE_NAME, id);
    }

    public List<RoleActions> findAll() {
        return roleActionsMapper.findAll(TABLE_NAME);
    }

    public void insert(RoleActions roleActions) {
        insert(roleActionsMapper, roleActions, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(RoleActions roleActions) {
        update(roleActionsMapper, roleActions, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        roleActionsMapper.deleteById(TABLE_NAME, id);
    }

    public void delete(List<QueryRule> rules) {
        roleActionsMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(roleActionsMapper, query, generateSelectFields(RoleActions.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public RoleActions queryOne(List<QueryRule> rules) {
        return queryOne(roleActionsMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(RoleActions.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), RoleActions.class);
    }

    public int countData(DataQuery query) {
        return countData(roleActionsMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = roleActionsMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }

    public List<String> findByRoleId(String roleId) {
        return roleActionsMapper.findActionsByRoleId(TABLE_NAME, roleId);
    }

    public List<String> findByRoleIds(List<String> roleIds) {
        if (roleIds.size() <= 0) {
            return new ArrayList<>();
        }
        return roleActionsMapper.findActionsByRoleIds(TABLE_NAME, roleIds);
    }

    /**[tree：树形结构使用]
     public List<RoleActions> findSubNodes(String id) {
     return roleActionsMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
     }
     */
    /**[tree：树形结构使用]
     public List<RoleActions> findByParentId(String parentId) {
     return roleActionsMapper.findByParentId(TABLE_NAME, parentId);
     }
     */
}
