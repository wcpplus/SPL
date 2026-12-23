package org.farm2.auth.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.UserRole;
import org.farm2.base.db.SuperDao;
import org.farm2.auth.domain.Role;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**角色 
 * @author cbtg自动生成  2025-1-6 15:10:13 
 */
@Repository
public class RoleDao extends SuperDao {
    @Autowired
    private RoleMapper roleMapper;
    private static String TABLE_NAME = "FARM2_AUTH_ROLE";
    private static String PRIMARY_KEY = "ID";


    public Role findById(String id) {
        return roleMapper.findById(TABLE_NAME, id);
    }

    public List<Role> findAll() {
        return roleMapper.findAll(TABLE_NAME);
    }

    public void insert(Role role) {
        insert(roleMapper, role, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(Role role) {
        update(roleMapper, role, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        roleMapper.deleteById(TABLE_NAME,id);
    }

    public void delete(List<QueryRule> rules) {
        roleMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(roleMapper, query, generateSelectFields(Role.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"));
    }

    public Role queryOne(List<QueryRule> rules) {
        return queryOne(roleMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(Role.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), Role.class);
    }
    public int countData(DataQuery query) {
        return countData(roleMapper, query, addAlias(TABLE_NAME, "A"));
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
        int n = roleMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }

    /**
     * KEYID 是否已被占用（不区分大小写），excludeId 用于编辑场景排除自身。
     * 空 keyid 直接返回 false，交由上层决定是否允许留空。
     */
    public boolean isKeyidExist(String excludeId, String keyid) {
        if (StringUtils.isBlank(keyid)) {
            return false;
        }
        if (StringUtils.isBlank(excludeId)) {
            excludeId = FarmUUID.getUUID32();
        }
        return roleMapper.isExistIgnoreCase(TABLE_NAME, excludeId, "KEYID", keyid) > 0;
    }

    public List<Role> findByKeyid(String keyid) {
        return roleMapper.findByKeyid(TABLE_NAME, keyid);
    }

    public List<Role> find(List<QueryRule> rules) {
        return roleMapper.find(TABLE_NAME, rules);
    }
    public List<Role> findByName(String name) {
        return roleMapper.findByName(TABLE_NAME, name);
    }
}
