package org.farm2.auth.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.dao.RoleDao;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmRole;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.auth.dao.ParameterDao;
import org.farm2.auth.dao.RoleParaDao;
import org.farm2.auth.domain.Parameter;
import org.farm2.auth.domain.Role;
import org.farm2.auth.domain.RolePara;
import org.farm2.auth.service.RoleParaServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 角色参数
 *
 * @author cbtg自动生成  2026-4-30 21:28:16
 */
@Service
@Slf4j
public class RoleParaServiceImpl implements RoleParaServiceInter {


    @Autowired
    private RoleParaDao roleParaDao;

    @Autowired
    private RoleDao roleDao;

    @Autowired
    private ParameterDao parameterDao;

    @Transactional
    @Override
    public RolePara insertRoleParaEntity(RolePara rolePara) {
        FarmDbFields.initInsertBean(rolePara, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(rolePara.getType(), "1", rolePara::setType);

        //1.ROLEKEY为空时通过post查出key写入
        if (StringUtils.isBlank(rolePara.getRolekey()) && StringUtils.isNotBlank(rolePara.getRoleid())) {
            Role role = roleDao.findById(rolePara.getRoleid());
            if (role != null) {
                rolePara.setRolekey(role.getKeyid());
            }
        }

        //2.角色参数必须校验，参数本身的USERABLE==1（即允许用户覆盖的）
        if (StringUtils.isNotBlank(rolePara.getPkey())) {
            Parameter parameter = parameterDao.findByKey(rolePara.getPkey());
            if (parameter == null || !"1".equals(parameter.getUserable())) {
                throw new FarmAppException(I18n.msg("该参数不允许角色自定义:?", rolePara.getPkey()));
            }
        }

        //3.添加新参数时，要清理掉角色下相同key的参数（就是相同角色只能有一个同key的角色参数）
        if (StringUtils.isNotBlank(rolePara.getRoleid()) && StringUtils.isNotBlank(rolePara.getPkey())) {
            roleParaDao.delete(DBRuleList.getInstance()
                    .add(new DBRule("ROLEID", rolePara.getRoleid(), "="))
                    .add(new DBRule("PKEY", rolePara.getPkey(), "="))
                    .toList());
        }

        roleParaDao.insert(rolePara);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        FarmCaches.getInstance().clearCache(FarmCacheKeys.ROLE_PARAMETER);
        return rolePara;
    }

    @Transactional
    @Override
    public RolePara editRoleParaEntity(RolePara rolePara) {
        RolePara saveRolePara = getRoleParaById(rolePara.getId());
        FarmExceptionUtils.throwNullEx(saveRolePara, I18n.msg("角色参数不存在:?", rolePara.getId()));
        saveRolePara.setId(rolePara.getId());
        saveRolePara.setCtime(rolePara.getCtime());
        saveRolePara.setEuserkey(rolePara.getEuserkey());
        saveRolePara.setState(rolePara.getState());
        saveRolePara.setNote(rolePara.getNote());
        saveRolePara.setName(rolePara.getName());
        saveRolePara.setPkey(rolePara.getPkey());
        saveRolePara.setPvalue(rolePara.getPvalue());
        saveRolePara.setRoleid(rolePara.getRoleid());
        saveRolePara.setRolekey(rolePara.getRolekey());

        FarmDbFields.initUpdateBean(saveRolePara, FarmUserContextLoader.getCurrentUser());
        roleParaDao.update(saveRolePara);
        FarmCaches.getInstance().clearCache(FarmCacheKeys.ROLE_PARAMETER);
        return saveRolePara;
    }

    @Transactional
    @Override
    public RolePara getRoleParaById(String id) {
        return roleParaDao.findById(id);
    }

    @Override
    public List<RolePara> getRoleParas(DataQuery query) {
        return roleParaDao.queryData(query.setCount(false)).getData(RolePara.class);
    }


    @Transactional
    @Override
    public DataResult searchRolePara(DataQuery query) {
        DataResult result = roleParaDao.queryData(query);
        return result;
    }

    @Override
    public int getRoleParaNum(DataQuery query) {
        return roleParaDao.countData(query);
    }


    @Transactional
    @Override
    public void delRolePara(String id) {
        /*[tree：树形结构使用]
        if ( roleParaDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        roleParaDao.deleteById(id);
        FarmCaches.getInstance().clearCache(FarmCacheKeys.ROLE_PARAMETER);
    }

    @Override
    public int getNum(DataQuery query) {
        return roleParaDao.countData(query);
    }

    @Override
    public int getRoleParasNum(String roleId) {
        return roleParaDao.countData(DataQuery.getInstance().addRule(new DBRule("ROLEID", roleId, "=")));
    }

    /**
     * @param key
     * @param currentUser
     * @return 没有自定义参数时返回空null
     */
    @Override
    public String getParameterByKey(String key, FarmUserContext currentUser, boolean isCache) {
        if (currentUser == null || currentUser.getRoles() == null) {
            return null;
        }
        List<FarmRole> roles = currentUser.getRoles();
        for (FarmRole role : roles) {
            String roleId = role.getId();
            String roleVal = getParameterByKey(key, roleId, isCache);
            if (StringUtils.isNotBlank(roleVal)) {
                return roleVal;
            }
        }
        return null;
    }

    @Override
    public String getParameterByKey(String paraKey, String roleId, boolean isCache) {
        return FarmCaches.getInstance().getCacheData(FarmCaches.getKey(paraKey, roleId), FarmCacheKeys.ROLE_PARAMETER, new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                RolePara rolePara = roleParaDao.queryOne(DBRuleList.getInstance()
                        .add(new DBRule("ROLEID", roleId, "="))
                        .add(new DBRule("PKEY", paraKey, "="))
                        .toList());
                return rolePara != null ? rolePara.getPvalue() : null;
            }
        });
    }
}
