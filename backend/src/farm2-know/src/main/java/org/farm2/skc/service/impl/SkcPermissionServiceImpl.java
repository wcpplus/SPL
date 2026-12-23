package org.farm2.skc.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.AuthDataPerm;
import org.farm2.auth.service.AuthDataPermServiceInter;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.skc.dao.SkcKnowTypeDao;
import org.farm2.skc.dao.SkcTypeDao;
import org.farm2.skc.domain.SkcKnowType;
import org.farm2.skc.domain.SkcPermission;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.dto.SkcDelPermDto;
import org.farm2.skc.dto.SkcPermissionAddDto;
import org.farm2.skc.enums.FarmPermAppModelEnum;
import org.farm2.skc.enums.FarmPermModelEnum;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 授权信息（知识库适配层门面）。
 * <p>
 * 通用数据级ACL能力已抽取至 farm2-auth 的 {@link AuthDataPermServiceInter}（表 FARM2_AUTH_DATAPERM），
 * 本类保留知识库专属语义：分类树递归授权（isLoadSub/isLoadParent）、treecode 父级展开、
 * 分类↔知识关系解析、分类管理权判定。接口对调用方保持原样，通用操作全部委托给 auth 服务。
 *
 * @author cbtg自动生成  2025-5-8 12:40:57
 */
@Service
@Slf4j
public class SkcPermissionServiceImpl implements SkcPermissionServiceInter {
    @Autowired
    private SkcKnowTypeDao skcTypeKnowDao;
    @Autowired
    private SkcTypeDao skcTypeDao;
    @Autowired
    private RoleServiceInter roleServiceImpl;
    @Autowired
    private AuthDataPermServiceInter authDataPermServiceImpl;

    @Transactional
    @Override
    public SkcPermission insertPermission(SkcPermission skcPermission) {
        //分类资源：解析分类标题（通用核心不查询业务表，标题由本适配层传入）
        if (skcPermission.getAppmodel().equals(FarmPermAppModelEnum.TYPE.name())) {
            SkcType type = skcTypeDao.findById(skcPermission.getAppid());
            if (type == null) {
                throw new RuntimeException("分类不存在:" + skcPermission.getAppid());
            }
            skcPermission.setApptitle(type.getName());
        }
        AuthDataPerm perm = FarmBeanUtils.copyProperties(skcPermission, new AuthDataPerm());
        authDataPermServiceImpl.insertDataPerm(perm);
        //回写 insert 生成的 id/审计字段（auth 服务操作的是副本）
        return FarmBeanUtils.copyProperties(perm, skcPermission);
    }

    @Transactional
    @Override
    public SkcPermission editSkcPermissionEntity(SkcPermission skcPermission) {
        AuthDataPerm saved = authDataPermServiceImpl.editDataPermEntity(FarmBeanUtils.copyProperties(skcPermission, new AuthDataPerm()));
        return FarmBeanUtils.copyProperties(saved, skcPermission);
    }

    @Transactional
    @Override
    public SkcPermission getSkcPermissionById(String id) {
        AuthDataPerm perm = authDataPermServiceImpl.getDataPermById(id);
        return perm == null ? null : FarmBeanUtils.copyProperties(perm, new SkcPermission());
    }

    @Override
    public List<SkcPermission> getSkcPermissions(DataQuery query) {
        return authDataPermServiceImpl.getDataPerms(query).stream()
                .map(node -> FarmBeanUtils.copyProperties(node, new SkcPermission()))
                .collect(Collectors.toList());
    }


    @Transactional
    @Override
    public DataResult searchSkcPermission(DataQuery query) {
        return authDataPermServiceImpl.searchDataPerm(query);
    }

    @Override
    public int getSkcPermissionNum(DataQuery query) {
        return authDataPermServiceImpl.getDataPermNum(query);
    }


    @Transactional
    @Override
    public void delSkcPermission(String id) {
        authDataPermServiceImpl.delDataPerm(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return authDataPermServiceImpl.getDataPermNum(query);
    }

    @Transactional
    @Override
    public int getPermNum(String appId, FarmPermAppModelEnum farmPermAppModelEnum, FarmPermModelEnum farmPermModelEnum, boolean isCache) {
        return authDataPermServiceImpl.getPermNum(appId, farmPermAppModelEnum.name(), farmPermModelEnum.name(), isCache);
    }

    @Transactional
    @Override
    public void addPermissions(SkcPermissionAddDto skcPermissionDto) {
        for (String key : skcPermissionDto.getObjkey().split(",")) {
            SkcPermission permission = FarmBeanUtils.copyProperties(skcPermissionDto, new SkcPermission());
            permission.setObjkey(key);
            // 【重要】先给原分类授权。后续 isLoadSub / isLoadParent 分支会 mutate permission.appid，
            // 若把这一行放到最后，permission.appid 已是最后一个子/父分类的 id，原分类会被漏授权
            insertPermission(permission);
            if (skcPermissionDto.getAppmodel().equals(FarmPermAppModelEnum.TYPE.name()) && skcPermissionDto.getIsLoadSub() != null && skcPermissionDto.getIsLoadSub()) {
                //加载同步到所有子分类
                List<SkcType> subTypes = skcTypeDao.getSubTypes(skcPermissionDto.getAppid());
                for (SkcType type : subTypes) {
                    permission.setAppid(type.getId());
                    insertPermission(permission);
                }
            }
            if (skcPermissionDto.getAppmodel().equals(FarmPermAppModelEnum.TYPE.name()) && skcPermissionDto.getIsLoadParent() != null && skcPermissionDto.getIsLoadParent()) {
                //加载同步到所有父亲分类
                List<SkcType> subTypes = skcTypeDao.getParents(skcPermissionDto.getAppid());
                for (SkcType type : subTypes) {
                    permission.setAppid(type.getId());
                    insertPermission(permission);
                }
            }
        }
    }

    @Override
    public void delSkcPermission(SkcDelPermDto ids) {
        for (String id : ids.getIds()) {
            SkcPermission permission = getSkcPermissionById(id);
            if (permission.getAppmodel().equals(FarmPermAppModelEnum.TYPE.name()) && ids.getIsLoadSub() != null && ids.getIsLoadSub()) {
                List<SkcType> subTypes = skcTypeDao.getSubTypes(permission.getAppid());
                for (SkcType type : subTypes) {
                    authDataPermServiceImpl.delPermByAppObj(type.getId(), permission.getPermmodel(), permission.getObjmodel(), permission.getObjkey());
                }
            }
            if (permission.getAppmodel().equals(FarmPermAppModelEnum.TYPE.name()) && ids.getIsLoadParent() != null && ids.getIsLoadParent()) {
                List<SkcType> subTypes = skcTypeDao.getParents(permission.getAppid());
                for (SkcType type : subTypes) {
                    authDataPermServiceImpl.delPermByAppObj(type.getId(), permission.getPermmodel(), permission.getObjmodel(), permission.getObjkey());
                }
            }
            delSkcPermission(id);
        }
    }

    @Transactional
    @Override
    public void delSkcPermissionsByAppid(String appid) {
        authDataPermServiceImpl.delPermsByApp(appid);
    }

    @Transactional
    @Override//获得分类知识ids
    public Set<String> getTypeKnowids(Set<String> typeids, boolean isByCache) {
        Set<String> knowIds = new HashSet<>();
        for (String typeId : typeids) {
            knowIds.addAll(getTypeKnowids(typeId, isByCache));
        }
        return knowIds;
    }

    @Transactional
    @Override
    public Set<String> getTypeObjkeys(Set<String> typeids, FarmPermModelEnum permModel, boolean isByCache) {
        //获得分类授权的授权对象ids
        return authDataPermServiceImpl.getAppObjkeys(typeids, FarmPermAppModelEnum.TYPE.name(), permModel.name(), isByCache);
    }

    //获得分类知识id
    private Set<String> getTypeKnowids(String typeid, boolean isByCache) {
        Set<String> knowIds = null;
        if (isByCache && FarmCaches.getInstance().isCacheData(typeid, FarmCacheKeys.PERMISSION_TYPE_KNOWIDS)) {
            knowIds = FarmCaches.getInstance().getCacheData(typeid, FarmCacheKeys.PERMISSION_TYPE_KNOWIDS);
        } else {
            knowIds = skcTypeKnowDao.find(DBRuleList.getInstance()//
                    .add(new DBRule("TYPEID", typeid, "="))//
                    .toList()).stream().map(node -> node.getKnowid()).collect(Collectors.toSet());
            FarmCaches.getInstance().putCacheData(typeid, knowIds, FarmCacheKeys.PERMISSION_TYPE_KNOWIDS);
        }
        if (knowIds == null) {
            knowIds = new HashSet<>();
        }
        return knowIds;
    }


    @Transactional
    @Override//获得用户的授权分类
    public Set<String> getUserTypeids(String userkey, FarmPermModelEnum permModel, boolean isByCache, boolean isContainNoPermission, boolean isContainParentids) {
        Set<String> typeIds = new HashSet<>();
        if (StringUtils.isNotBlank(userkey)) {
            Set<String> roleKeys = roleServiceImpl.getUserRoles(userkey, true).stream().map(node -> node.getKey()).collect(Collectors.toSet());
            for (String roleKey : roleKeys) {
                typeIds.addAll(getRoleTypeids(roleKey, permModel, isByCache, isContainParentids));
            }
        }
        if (isContainNoPermission) {
            typeIds.addAll(getNoPermissionTypeids(permModel, isByCache, isContainParentids));
        }
        return typeIds;
    }

    @Transactional
    @Override//获得用户的授权分类
    public Set<String> getUserAppids(String userkey, FarmPermModelEnum permModel, FarmPermAppModelEnum appModel, boolean isCache) {
        return authDataPermServiceImpl.getUserAppids(userkey, permModel.name(), appModel.name(), isCache);
    }

    public Set<String> getRoleTypeids(String roleKey, FarmPermModelEnum permModel, boolean isByCache, boolean isContainParentids) {
        Set<String> typeIds = null;
        String key = FarmCaches.getKey(roleKey, permModel.name(), isContainParentids ? "_ALLPARENT" : "_NONE");
        if (isByCache && FarmCaches.getInstance().isCacheData(key, FarmCacheKeys.PERMISSION_ROLE_TYPEIDS)) {
            typeIds = FarmCaches.getInstance().getCacheData(key, FarmCacheKeys.PERMISSION_ROLE_TYPEIDS);
        } else {
            typeIds = new HashSet<>();
            Set<String> grantedTypeids = authDataPermServiceImpl.getAppidsByObj(roleKey, permModel.name(), FarmPermAppModelEnum.TYPE.name(), isByCache);
            for (String typeid : grantedTypeids) {
                typeIds.add(typeid);
                if (isContainParentids) {
                    SkcType type = skcTypeDao.findById(typeid);
                    if (type != null) {
                        typeIds.addAll(FarmStringUtils.splitStringByLength(type.getTreecode(), 32));
                    }
                }
            }
            FarmCaches.getInstance().putCacheData(key, typeIds, FarmCacheKeys.PERMISSION_ROLE_TYPEIDS);
        }
        if (typeIds == null) {
            typeIds = new HashSet<>();
        }
        return typeIds;
    }

    /**
     * 获得没有设置权限的默认分类ids
     *
     * @param permModel
     * @param isByCache
     * @return
     */
    public Set<String> getNoPermissionTypeids(FarmPermModelEnum permModel, boolean isByCache, boolean isContainParentids) {
        Set<String> ids = new HashSet<>();
        String key = FarmCaches.getKey(permModel.name(), isContainParentids ? "_ALLPARENT" : "_NONE");
        if (isByCache && FarmCaches.getInstance().isCacheData(key, FarmCacheKeys.PERMISSION_NO_PERM_TYPEIDS)) {
            ids = FarmCaches.getInstance().getCacheData(key, FarmCacheKeys.PERMISSION_NO_PERM_TYPEIDS);
        } else {
            List<SkcType> types = skcTypeDao.find(DBRuleList.getInstance().toList());
            for (SkcType type : types) {
                int num = authDataPermServiceImpl.countPerms(type.getId(), FarmPermAppModelEnum.TYPE.name(), permModel.name());
                if (num <= 0) {
                    ids.add(type.getId());
                    if (isContainParentids) {
                        //加载所有父分类会导致一种情况，父分类没有权限，但是子分类有权限时会跨权限加载父分类，不安全
                        // ids.addAll(FarmStringUtils.splitStringByLength(type.getTreecode(), 32));
                        ids.addAll(List.of(type.getId()));
                    }
                }
            }
            FarmCaches.getInstance().putCacheData(key, ids, FarmCacheKeys.PERMISSION_NO_PERM_TYPEIDS);
        }
        if (ids == null) {
            ids = new HashSet<>();
        }
        return ids;
    }


    @Transactional
    @Override//获得用户的知识id
    public Set<String> getUserReadKnowids(String userkey, boolean isByCache) {
        //获得用户分类
        Set<String> typeids = getUserTypeids(userkey, FarmPermModelEnum.KNOW_READ, isByCache, true, false);
        //获得用户知识
        Set<String> knowids = getTypeKnowids(typeids, isByCache);
        return knowids;
    }

    @Override
    public Set<String> getUserReadTypeids(String userkey, boolean isByCache) {
        //获得用户分类
        Set<String> typeids = getUserTypeids(userkey, FarmPermModelEnum.KNOW_READ, isByCache, true, true);
        return typeids;
    }

    @Override
    public Set<String> getUserWriteTypeids(String userkey, boolean isByCache) {
        //获得用户分类
        Set<String> typeids = getUserTypeids(userkey, FarmPermModelEnum.KNOW_CREAT, isByCache, true, true);
        return typeids;
    }

    @Transactional
    @Override
    public Set<String> getRolesPermissionTypeIds(Set<String> roleKeys, FarmPermModelEnum farmPermModelEnum, boolean isByCache, boolean isContainNoPermission) {
        Set<String> typeIds = new HashSet<>();
        for (String rolekey : roleKeys) {
            typeIds.addAll(getRoleTypeids(rolekey, farmPermModelEnum, isByCache, false));
        }
        if (isContainNoPermission) {
            typeIds.addAll(getNoPermissionTypeids(farmPermModelEnum, isByCache, false));
        }
        return typeIds;
    }

    @Override
    public boolean isCurrentUserTypeSuperMng() {
        if (!FarmUserContextLoader.isLogin()) {
            return false;
        }
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        return user != null && user.isSuperManager();
    }

    @Override
    public Set<String> getCurrentUserMngTypeTreecodes(boolean isByCache) {
        Set<String> treecodes = new HashSet<>();
        if (!FarmUserContextLoader.isLogin()) {
            return treecodes;
        }
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        Set<String> roleKeys = user.getRoles().stream().map(node -> node.getKey()).collect(Collectors.toSet());
        //获得角色被直接授权「分类管理」的分类
        Set<String> typeids = getRolesPermissionTypeIds(roleKeys, FarmPermModelEnum.TYPE_MNG, isByCache, false);
        for (String typeid : typeids) {
            SkcType type = skcTypeDao.findById(typeid);
            if (type != null && StringUtils.isNotBlank(type.getTreecode())) {
                treecodes.add(type.getTreecode());
            }
        }
        return treecodes;
    }

    @Override
    public Set<String> getCurrentUserMngTypeids(boolean isByCache) {
        Set<String> typeids = new HashSet<>();
        if (!FarmUserContextLoader.isLogin()) {
            return typeids;
        }
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        Set<String> roleKeys = user.getRoles().stream().map(node -> node.getKey()).collect(Collectors.toSet());
        //直接授权「分类管理」的分类
        Set<String> grantedTypeids = getRolesPermissionTypeIds(roleKeys, FarmPermModelEnum.TYPE_MNG, isByCache, false);
        typeids.addAll(grantedTypeids);
        //补充全部子孙分类（继承管理权）
        for (String typeid : grantedTypeids) {
            for (SkcType subType : skcTypeDao.getSubTypes(typeid)) {
                typeids.add(subType.getId());
            }
        }
        return typeids;
    }

    @Override
    public boolean isCurrentUserCanMngType(String typeid) {
        if (isCurrentUserTypeSuperMng()) {
            return true;
        }
        if (StringUtils.isBlank(typeid) || typeid.equals("NONE")) {
            //根节点仅超级管理员可管理
            return false;
        }
        SkcType type = skcTypeDao.findById(typeid);
        if (type == null || StringUtils.isBlank(type.getTreecode())) {
            return false;
        }
        //treecode由上级treecode+本节点id拼接而成，前缀匹配即命中"授权分类或其子孙"
        Set<String> mngTreecodes = getCurrentUserMngTypeTreecodes(true);
        for (String treecode : mngTreecodes) {
            if (type.getTreecode().startsWith(treecode)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void checkCurrentUserTypeMngPop(String typeid) {
        if (!isCurrentUserCanMngType(typeid)) {
            String typeName = typeid;
            if (StringUtils.isNotBlank(typeid) && !typeid.equals("NONE")) {
                SkcType type = skcTypeDao.findById(typeid);
                if (type != null) {
                    typeName = type.getName();
                }
            } else {
                typeName = "根分类";
            }
            throw new RuntimeException("当前用户无分类「" + typeName + "」的管理权限，请联系管理员确认当前权限并尝试刷新服务缓存");
        }
    }

    @Override
    public boolean isCurrentUserCanMngKnow(String knowid) {
        if (isCurrentUserTypeSuperMng()) {
            return true;
        }
        List<SkcKnowType> relations = skcTypeKnowDao.find(DBRuleList.getInstance()
                .add(new DBRule("KNOWID", knowid, "=")).toList());
        if (relations.isEmpty()) {
            //无分类的（私有）知识不归任何分类管理员管，仅超级管理员可管理
            return false;
        }
        Set<String> mngTypeids = getCurrentUserMngTypeids(true);
        for (SkcKnowType relation : relations) {
            if (mngTypeids.contains(relation.getTypeid())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void checkCurrentUserKnowMngPop(String knowid) {
        if (!isCurrentUserCanMngKnow(knowid)) {
            throw new RuntimeException("当前用户无该知识的管理权限（需要其归属分类的「分类管理」授权），请联系管理员确认当前权限并尝试刷新服务缓存");
        }
    }

    @Transactional
    @Override
    public void copyPermissionTo(String appidSource, String appidTarget, String appTitleTarget, FarmPermAppModelEnum appModel) {
        authDataPermServiceImpl.copyPermissionTo(appidSource, appidTarget, appTitleTarget, appModel.name());
    }
}
