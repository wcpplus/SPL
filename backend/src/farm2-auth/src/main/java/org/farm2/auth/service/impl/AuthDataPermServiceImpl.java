package org.farm2.auth.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.dao.AuthDataPermDao;
import org.farm2.auth.domain.AuthDataPerm;
import org.farm2.auth.dto.AuthDataPermAddDto;
import org.farm2.auth.service.AuthDataPermServiceInter;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 数据级授权服务实现（通用资源ACL），由 SkcPermissionServiceImpl 抽取通用部分而来。
 * 资源树递归逻辑保留在各业务模块的适配层。
 *
 * @author cbtg自动生成  2025-5-8 12:40:57
 */
@Service
@Slf4j
public class AuthDataPermServiceImpl implements AuthDataPermServiceInter {
    @Autowired
    private AuthDataPermDao authDataPermDao;
    @Autowired
    private RoleServiceInter roleServiceImpl;

    @Transactional
    @Override
    public AuthDataPerm insertDataPerm(AuthDataPerm perm) {
        //同对象同权限模型的旧授权先删后插（避免重复授权）
        authDataPermDao.delete(DBRuleList.getInstance()//
                .add(new DBRule("APPID", perm.getAppid(), "="))//
                .add(new DBRule("PERMMODEL", perm.getPermmodel(), "="))//
                .add(new DBRule("OBJMODEL", perm.getObjmodel(), "=")) //
                .add(new DBRule("OBJKEY", perm.getObjkey(), "="))
                .toList());
        //通用核心不查询业务表解析标题：标题由调用方传入，为空兜底为appid
        if (StringUtils.isBlank(perm.getApptitle())) {
            perm.setApptitle(perm.getAppid());
        }
        FarmDbFields.initInsertBean(perm, FarmUserContextLoader.getCurrentUser());
        authDataPermDao.insert(perm);
        return perm;
    }

    @Transactional
    @Override
    public AuthDataPerm editDataPermEntity(AuthDataPerm perm) {
        AuthDataPerm savePerm = getDataPermById(perm.getId());
        FarmExceptionUtils.throwNullEx(savePerm, I18n.msg("授权信息不存在:?", perm.getId()));
        savePerm.setId(perm.getId());
        savePerm.setCtime(perm.getCtime());
        savePerm.setCuserkey(perm.getCuserkey());
        savePerm.setState(perm.getState());
        savePerm.setNote(perm.getNote());
        savePerm.setAppid(perm.getAppid());
        savePerm.setApptitle(perm.getApptitle());
        savePerm.setAppmodel(perm.getAppmodel());
        savePerm.setPermmodel(perm.getPermmodel());
        savePerm.setObjkey(perm.getObjkey());
        savePerm.setObjmodel(perm.getObjmodel());
        FarmDbFields.initUpdateBean(savePerm, FarmUserContextLoader.getCurrentUser());
        authDataPermDao.update(savePerm);
        return savePerm;
    }

    @Transactional
    @Override
    public void delDataPerm(String id) {
        authDataPermDao.deleteById(id);
    }

    @Override
    public AuthDataPerm getDataPermById(String id) {
        return authDataPermDao.findById(id);
    }

    @Override
    public List<AuthDataPerm> getDataPerms(DataQuery query) {
        return authDataPermDao.queryData(query.setCount(false)).getData(AuthDataPerm.class);
    }

    @Override
    public DataResult searchDataPerm(DataQuery query) {
        return authDataPermDao.queryData(query);
    }

    @Override
    public int getDataPermNum(DataQuery query) {
        return authDataPermDao.countData(query);
    }

    @Override
    public int getPermNum(String appId, String appModel, String permModel, boolean isCache) {
        return FarmCaches.getInstance().getCacheData(FarmCaches.getKey(appId, appModel, permModel), FarmCacheKeys.PERMISSION_NUM_BY_APP, new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                return countPerms(appId, appModel, permModel);
            }
        }, isCache);
    }

    @Override
    public int countPerms(String appid, String appModel, String permModel) {
        return authDataPermDao.countData(DBRuleList.getInstance()
                .add(new DBRule("APPID", appid, "="))
                .add(new DBRule("APPMODEL", appModel, "="))
                .add(new DBRule("PERMMODEL", permModel, "="))
                .toList());
    }

    @Transactional
    @Override
    public void addPermissions(AuthDataPermAddDto dto) {
        for (String key : dto.getObjkey().split(",")) {
            AuthDataPerm permission = FarmBeanUtils.copyProperties(dto, new AuthDataPerm());
            permission.setObjkey(key);
            insertDataPerm(permission);
        }
    }

    @Override
    public void delPermissions(List<String> ids) {
        for (String id : ids) {
            delDataPerm(id);
        }
    }

    @Override
    public void delPermByAppObj(String appid, String permModel, String objmodel, String objkey) {
        authDataPermDao.delete(DBRuleList.getInstance()//
                .add(new DBRule("APPID", appid, "="))//
                .add(new DBRule("PERMMODEL", permModel, "="))//
                .add(new DBRule("OBJMODEL", objmodel, "=")) //
                .add(new DBRule("OBJKEY", objkey, "="))
                .toList());
    }

    @Override
    public void delPermsByApp(String appid) {
        authDataPermDao.delete(DBRuleList.getInstance().add(new DBRule("APPID", appid, "=")).toList());
    }

    @Override
    public Set<String> getAppObjkeys(Set<String> appids, String appModel, String permModel, boolean isByCache) {
        Set<String> objkeys = new HashSet<>();
        for (String appid : appids) {
            String cacheKey = FarmCaches.getKey(appid, permModel);
            Set<String> appObjkeys = new HashSet<>();
            if (isByCache && FarmCaches.getInstance().isCacheData(cacheKey, FarmCacheKeys.PERMISSION_TYPE_OBJKEYS)) {
                appObjkeys = FarmCaches.getInstance().getCacheData(cacheKey, FarmCacheKeys.PERMISSION_TYPE_OBJKEYS);
            } else {
                List<AuthDataPerm> perms = authDataPermDao.find(DBRuleList.getInstance()
                        .add(new DBRule("APPID", appid, "="))//
                        .add(new DBRule("PERMMODEL", permModel, "="))//
                        .add(new DBRule("APPMODEL", appModel, "="))//
                        .toList());
                appObjkeys = perms.stream().map(AuthDataPerm::getObjkey).collect(Collectors.toSet());
                FarmCaches.getInstance().putCacheData(cacheKey, appObjkeys, FarmCacheKeys.PERMISSION_TYPE_OBJKEYS);
            }
            objkeys.addAll(appObjkeys);
        }
        return objkeys;
    }

    @Override
    public Set<String> getAppidsByObj(String objkey, String permModel, String appModel, boolean isByCache) {
        List<AuthDataPerm> perms = authDataPermDao.find(DBRuleList.getInstance()
                .add(new DBRule("OBJKEY", objkey, "="))//
                .add(new DBRule("PERMMODEL", permModel, "="))//
                .add(new DBRule("APPMODEL", appModel, "="))//
                .toList());
        return perms.stream().map(AuthDataPerm::getAppid).collect(Collectors.toSet());
    }

    @Override
    public Set<String> getUserAppids(String userkey, String permModel, String appModel, boolean isCache) {
        return FarmCaches.getInstance().getCacheData(FarmCaches.getKey(userkey, permModel, appModel), FarmCacheKeys.PERMISSION_USER_APPS, new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                Set<String> appIds = new HashSet<>();
                if (StringUtils.isNotBlank(userkey)) {
                    Set<String> roleKeys = roleServiceImpl.getUserRoles(userkey, isCache).stream().map(node -> node.getKey()).collect(Collectors.toSet());
                    for (String roleKey : roleKeys) {
                        appIds.addAll(getAppidsByObj(roleKey, permModel, appModel, isCache));
                    }
                }
                return appIds;
            }
        }, isCache);
    }

    @Transactional
    @Override
    public void copyPermissionTo(String appidSource, String appidTarget, String appTitleTarget, String appModel) {
        List<AuthDataPerm> permissions = authDataPermDao.find(DBRuleList.getInstance()
                .add(new DBRule("APPID", appidSource, "="))
                .add(new DBRule("APPMODEL", appModel, "="))
                .toList());
        for (AuthDataPerm permission : permissions) {
            permission.setId(null);
            permission.setAppid(appidTarget);
            permission.setCtime(FarmTimeTool.getTimeDate14());
            permission.setCuserkey(FarmUserContextLoader.getCurrentUserKey());
            permission.setApptitle(appTitleTarget);
            authDataPermDao.insert(permission);
        }
    }
}
