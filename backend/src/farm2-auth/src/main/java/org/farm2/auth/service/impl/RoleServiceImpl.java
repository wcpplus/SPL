package org.farm2.auth.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.dao.AuthRoleRtypeDao;
import org.farm2.auth.dao.RoleActionsDao;
import org.farm2.auth.dao.RoleParaDao;
import org.farm2.auth.dao.UserRoleDao;
import org.farm2.auth.domain.RoleActions;
import org.farm2.auth.domain.UserRole;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmRole;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.auth.dao.RoleDao;
import org.farm2.auth.domain.Role;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 角色
 *
 * @author cbtg自动生成  2025-1-6 15:10:13
 */
@Service
@Slf4j
public class RoleServiceImpl implements RoleServiceInter {
    @Autowired
    private RoleActionsDao roleActionsDao;
    @Autowired
    private UserRoleDao userRoleDao;
    @Autowired
    private RoleDao roleDao;
    @Autowired
    private RoleParaDao roleParaDao;
    @Autowired
    private AuthRoleRtypeDao authRoleRtypeDao;

    @Transactional
    @Override
    public Role insertRoleEntity(Role role) {
        // 角色 KEYID 需全局唯一（不区分大小写）；空值放行，交由业务视需要决定是否留空。
        assertKeyidUnique(null, role.getKeyid());
        FarmDbFields.initInsertBean(role, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(role.getType(), "1", role::setType);
        roleDao.insert(role);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return role;
    }

    @Transactional
    @Override
    public Role editRoleEntity(Role role) {
        Role saveRole = getRoleById(role.getId());
        FarmExceptionUtils.throwNullEx(saveRole, I18n.msg("角色不存在:?", role.getId()));
        // 编辑时排除自身后校验 KEYID 唯一性，避免与其他角色冲突。
        assertKeyidUnique(saveRole.getId(), role.getKeyid());
        saveRole.setState(role.getState());
        saveRole.setNote(role.getNote());
        saveRole.setName(role.getName());
        saveRole.setKeyid(role.getKeyid());
        FarmDbFields.initUpdateBean(saveRole, FarmUserContextLoader.getCurrentUser());
        roleDao.update(saveRole);
        return saveRole;
    }

    /**
     * 校验角色 KEYID 唯一性（不区分大小写）。
     * 与 LocalUserServiceImpl 中 LOGINNAME 校验保持一致的错误抛出方式，方便前端统一处理。
     */
    private void assertKeyidUnique(String excludeId, String keyid) {
        if (roleDao.isKeyidExist(excludeId, keyid)) {
            throw new FarmAppException(I18n.msg("角色key已经存在：?", keyid));
        }
    }

    @Transactional
    @Override
    public Role getRoleById(String id) {
        return roleDao.findById(id);
    }

    @Override
    public List<Role> getRoles(DataQuery query) {
        return roleDao.queryData(query.setCount(false)).getData(Role.class);
    }


    @Transactional
    @Override
    public DataResult searchRole(DataQuery query) {
        DataResult result = roleDao.queryData(query);
        return result;
    }

    @Override
    public int getRoleNum(DataQuery query) {
        return roleDao.countData(query);
    }


    @Transactional
    @Override
    public void delRole(String id) {
        //删除角色参数
        roleParaDao.delete(DBRule.getInstance("ROLEID", id, "=").getRules());
        //删除角色菜单
        roleActionsDao.delete(DBRule.getInstance("ROLEID", id, "=").getRules());
        //删除角色用户
        userRoleDao.delete(DBRule.getInstance("ROLEID", id, "=").getRules());
        //删除角色与角色类别的绑定（否则角色类别上的角色数量不会减少）
        authRoleRtypeDao.delete(DBRule.getInstance("ROLEID", id, "=").getRules());
        roleDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return roleDao.countData(query);
    }

    @Transactional
    @Override
    public void saveRoleActions(String roleid, List<String> actionsids) {
        roleActionsDao.delete(DBRule.getInstance("ROLEID", roleid, "=").getRules());
        for (String actionsid : actionsids) {
            RoleActions pactions = new RoleActions();
            pactions.setActionsid(actionsid);
            pactions.setRoleid(roleid);
            roleActionsDao.insert(pactions);
        }
    }

    @Override
    public List<String> findActions(String roleId) {
        List<String> actions = roleActionsDao.findByRoleId(roleId);
        return actions;
    }

    @Transactional
    @Override
    public void saveRoleUser(String loginname, List<String> roles) {
        userRoleDao.delete(DBRule.getInstance("USERKEY", loginname, "=").getRules());
        if (roles != null) {
            for (String roleid : roles) {
                UserRole srole = new UserRole();
                srole.setUserkey(loginname);
                srole.setRoleid(roleid);
                userRoleDao.insert(srole);
            }
        }
        FarmCaches.getInstance().removeCacheData(loginname, FarmCacheKeys.LOGIN_USER);
    }

    @Transactional
    @Override
    public void saveRoleUser(List<String> userkeys, String roleid) {
        for (String loginname : userkeys) {
            userRoleDao.delete(DBRuleList.getInstance()//
                    .add(new DBRule("USERKEY", loginname, "="))//
                    .add(new DBRule("ROLEID", roleid, "="))//
                    .toList());
            UserRole srole = new UserRole();
            srole.setUserkey(loginname);
            srole.setRoleid(roleid);
            userRoleDao.insert(srole);
        }
    }

    @Override
    public List<String> getUserRoleIds(String loginname) {
        DataResult result = userRoleDao.queryData(DataQuery.getInstance().setPageSizeAll().setCount(false).addRule(new DBRule("USERKEY", loginname, "=")));
        List<String> ids = result.getData().stream().map(new Function<Map<String, Object>, String>() {
            @Override
            public String apply(Map<String, Object> stringObjectMap) {
                return (String) stringObjectMap.get("ROLEID");
            }
        }).toList();
        return ids;
    }

    @Override
    public List<FarmRole> getUserRoles(String loginname, boolean isCache) {
        FarmCachesCreator creator = new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                List<Role> roles = new ArrayList<>();
                List<FarmRole> fposts = new ArrayList<>();
                Set<String> roleIds = new HashSet<>();
                for (String roleid : getUserRoleIds(loginname)) {
                    Role role = roleDao.findById(roleid);
                    roles.add(role);
                }
                for (Role role : roles) {
                    if (!roleIds.contains(role.getId())) {
                        roleIds.add(role.getId());
                        FarmRole fpost = new FarmRole(role.getKeyid(), role.getName(), role.getId());
                        fposts.add(fpost);
                    }
                }
                return fposts;
            }
        };
        return FarmCaches.getInstance().getCacheData(loginname, FarmCacheKeys.USER_ROLES, creator, isCache);
    }

    @Override
    public Role getRoleByKey(String key) {
        List<Role> roles = roleDao.findByKeyid(key);
        return roles.size() > 0 ? roles.get(0) : null;
    }

    @Override
    public int getRoleUserNum(String roleId) {
        return userRoleDao.countData(new DataQuery().addRule(new DBRule("ROLEID", roleId, "=")));
    }

    @Override
    public int getRoleActionNum(String roleId) {
        return roleActionsDao.countData(new DataQuery().addRule(new DBRule("ROLEID", roleId, "=")));
    }

    @Override
    public Set<String> getUserkeysByRoleKey(String rolekey) {
        Role role = getRoleByKey(rolekey);
        return userRoleDao.
                find(DBRuleList.getInstance()
                        .add(new DBRule("ROLEID", role.getId(), "="))
                        .toList()).stream().map(node -> node.getUserkey()).collect(Collectors.toSet());
    }

    @Override
    public Set<String> getUserkeysByRoleId(String roleid) {
        return userRoleDao.
                find(DBRuleList.getInstance()
                        .add(new DBRule("ROLEID", roleid, "="))
                        .toList()).stream().map(node -> node.getUserkey()).collect(Collectors.toSet());
    }

    @Override
    public List<Role> getUserRole(String loginname) {
        Set<String> roleIds = userRoleDao.
                find(DBRuleList.getInstance()
                        .add(new DBRule("USERKEY", loginname, "="))
                        .toList()).stream().map(node -> node.getRoleid()).collect(Collectors.toSet());
        List<Role> roles = roleDao.find(DBRuleList.getInstance().add(new WhereInRule("ID", roleIds)).toList());
        return roles;
    }

}
