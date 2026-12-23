package org.farm2.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.face.KnowAttachmentAccessFace;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.service.enums.FarmKnowPopEnum;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.dto.web.WebTypeDto;
import org.farm2.skc.enums.FarmPermModelEnum;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.tools.base.FarmCollectionUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

@Component
@Slf4j
public class WebPermissionService implements KnowAttachmentAccessFace {
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private RoleServiceInter roleServiceImpl;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;

    /**
     * 是否当前用户私有知识
     *
     * @param knowid
     * @return
     */
    private boolean isPrivateKnow(String knowid) {
        if (knowid == null || knowid.equals("NONE") || !FarmUserContextLoader.isLogin()) {
            return false;
        }
        return isPrivateKnowForUser(knowid, FarmUserContextLoader.getCurrentUser());
    }

    /**
     * 判断指定用户对某知识是否"私有"。
     * 语义：知识没有任何公开分类（getKnowViewTypes 为空），且该用户是知识创建人，则视为其私有。
     * 抽出这一层是为了让"以某用户视角计算权限"（如分享场景按分享人视角）复用同一份判断，避免 controller 层另写一遍。
     * 允许 user 为 null（未登录），此时直接返回 false。
     */
    private boolean isPrivateKnowForUser(String knowid, FarmUserContext user) {
        if (knowid == null || knowid.equals("NONE") || user == null) {
            return false;
        }
        if (skcTypeServiceImpl.getKnowViewTypes(knowid, false, true).size() <= 0) {
            SkcKnow know = skcKnowServiceImpl.getSkcKnowById(knowid);
            if (know != null && know.getCuserkey().equals(user.getLoginname())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 检查知识的阅读权限，没有权限就报错
     *
     * @param knowId
     */
    public void checkKnowPermissionByRead(String knowId) {
        if (isPrivateKnow(knowId)) {
            return;
        }
        if (!getUserKnowPermissions(knowId).contains(FarmKnowPopEnum.VIEW.name())) {
            throw new RuntimeException("当前用户无" + FarmKnowPopEnum.VIEW.getTitle() + "权限，请联系管理员确认当前权限并尝试刷新服务缓存");
        }
    }

    /**
     * 检查分类的编辑权限（当前知识的分类，当前用户是否有保存权限）
     *
     * @param types
     */
    public void checkKnowPermissionByWrite(List<WebTypeDto> types, String knowid) {
        Set<String> userTypeIds = skcPermissionServiceImpl.getUserWriteTypeids(FarmUserContextLoader.getCurrentUserKey(), true);
        for (WebTypeDto type : types) {
            if (!userTypeIds.contains(type.getId())) {
                if (StringUtils.isNotBlank(knowid)) {
                    //如果知识本来就有这个分类就不报错
                    List<WebTypeDto> hastypes = skcTypeServiceImpl.getKnowViewTypes(knowid, false, false);
                    Set<String> hasTypeids = hastypes.stream().map(node -> node.getId()).collect(Collectors.toSet());
                    if (hasTypeids.contains(type.getId())) {
                        continue;
                    }
                }
                throw new RuntimeException("当前用户无分类的写入权限:" + type.getName() + "，请联系管理员确认当前权限并尝试刷新服务缓存");
            }
        }
        if (StringUtils.isNotBlank(knowid)) {
            checkUserKnowPermissions(knowid, FarmKnowPopEnum.EDIT);
        }
    }

    /**
     * 检查当前用户权限，失败报错
     *
     * @param knowid
     * @param knowPop
     */
    public void checkUserKnowPermissions(String knowid, FarmKnowPopEnum knowPop) {
        if (isPrivateKnow(knowid)) {
            return;
        }
        if (!getUserKnowPermissions(knowid).contains(knowPop.name())) {
            throw new RuntimeException("当前用户无" + knowPop.getTitle() + "权限，请联系管理员确认当前权限并尝试刷新服务缓存");
        }
    }


    /**
     * 判断用户是否可以使用这个标签
     *
     * @param tagKey
     * @return
     */
    public boolean isUserUseTag(String tagKey) {
        //用户有权限的分类
        Set<String> userTypes = skcPermissionServiceImpl.getUserWriteTypeids(FarmUserContextLoader.getCurrentUserKey(), true);
        //检索标签的分类
        Set<String> tagTypes = skcTagServiceImpl.getTagTypeids(tagKey, true);
        return tagTypes.size() == 0 || FarmCollectionUtils.getIntersection(userTypes, tagTypes).size() > 0;
    }


    /**
     * 获得当前用户的知识权限(阅读权限单独处理)
     *
     * @param knowid
     * @return
     */
    public Set<String> getUserKnowPermissions(String knowid) {
        return getKnowPermissionsByUser(knowid, FarmUserContextLoader.getCurrentUser());
    }

    /**
     * Agent 附件文本读取口径：附件预览或附件下载任一权限即可。
     * 只有知识 VIEW、没有这两个权限时，不得通过搜索摘要、RAG 片段或详情工具获取附件内容。
     */
    @Override
    public boolean canReadAttachments(String knowId) {
        if (StringUtils.isBlank(knowId)) {
            return false;
        }
        Set<String> pops = getUserKnowPermissions(knowId);
        return pops.contains(FarmKnowPopEnum.FILE_VIEW.name())
                || pops.contains(FarmKnowPopEnum.FILE_DOWNLOAD.name());
    }

    /**
     * 按指定用户视角计算该知识的 pop 权限集合。
     * <p>
     * 抽出这个重载是为了服务"分享场景需要按分享人身份下发权限让渡集合"的诉求 —— 分享链接的语义是
     * 分享人把自己已有的权限传递给访问者，因此需要按分享人（而非当前访问者）身份计算，且必须使用与
     * {@link #getUserKnowPermissions(String)} 完全相同的判定链路（超管、分类管理员、审核短路、私有知识、
     * EDIT/DELETE 组合规则……），避免在 controller 层另写一份简化版逻辑漏掉边界条件。
     * <p>
     * 边界：
     * - user 为 null 时视为匿名访问者：所有分类级授权判断都会走"无角色"分支，天然返回空集。
     * - 缓存 key 以 (knowid, loginname) 为粒度，与已有 PERMISSION_USER_KNOW_POPS 模型一致，用户被撤权后
     *   凭同一 cacheKey 会失效再重算，符合"按当前权限"而非"按分享创建时快照"的口径。
     */
    public Set<String> getKnowPermissionsByUser(String knowid, FarmUserContext user) {
        if (isPrivateKnowForUser(knowid, user)) {
            return Set.of(FarmKnowPopEnum.KNOW_SHARE.name(), FarmKnowPopEnum.EDIT.name(), FarmKnowPopEnum.VIEW.name(), FarmKnowPopEnum.DELETE.name(), FarmKnowPopEnum.FILE_DOWNLOAD.name(), FarmKnowPopEnum.FILE_VIEW.name());
        }
        String userKey = user != null ? user.getLoginname() : "__ANONYMOUS__";
        String cacheKey = FarmCaches.getKey(knowid, userKey);
        if (FarmCaches.getInstance().isCacheData(cacheKey, FarmCacheKeys.PERMISSION_USER_KNOW_POPS)) {
            return FarmCaches.getInstance().getCacheData(cacheKey, FarmCacheKeys.PERMISSION_USER_KNOW_POPS);
        }
        Set<String> pops = new HashSet<>();
        //获得知识
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(knowid);
        if (know != null) {
            Set<String> roleKeys = new HashSet<>();
            if (user != null) {
                roleKeys = user.getRoles().stream().map(node -> node.getKey()).collect(Collectors.toSet());
            }
            //获得知识分类
            List<String> typeids = skcTypeServiceImpl.getKnowTypeIds(know.getId());
            {
                //判断当前角色是否有某个分类授权
                Set<String> userMngTypeids = skcPermissionServiceImpl.getRolesPermissionTypeIds(roleKeys,//
                        FarmPermModelEnum.TYPE_MNG, true, false);
                if (!Collections.disjoint(typeids, userMngTypeids) || (user != null && user.isSuperManager())) {
                    //分类管理员具有全部权限
                    for (FarmKnowPopEnum node : FarmKnowPopEnum.values()) {
                        pops.add(node.name());
                    }
                } else {
                    {
                        //判断当前角色是否有某个分类授权
                        Set<String> userTypeids = skcPermissionServiceImpl.getRolesPermissionTypeIds(roleKeys, //
                                FarmPermModelEnum.KNOW_READ, true, true);
                        if (!Collections.disjoint(typeids, userTypeids)) {
                            pops.add(FarmKnowPopEnum.VIEW.name());
                        }
                    }
                    {
                        //判断当前角色是否有某个分类授权
                        Set<String> userTypeids = skcPermissionServiceImpl.getRolesPermissionTypeIds(roleKeys, //
                                FarmPermModelEnum.KNOW_CREAT, true, true);
                        if (know.getEditpop().equals("0")) {
                            //知识仅创建人可编辑
                            if (user != null && know.getCuserkey().equals(user.getLoginname())) {
                                pops.add(FarmKnowPopEnum.EDIT.name());
                            }
                        } else {
                            //知识共享编辑权限
                            if (!Collections.disjoint(typeids, userTypeids)) {
                                pops.add(FarmKnowPopEnum.EDIT.name());
                            }
                        }
                    }
                    {
                        //判断当前角色是否有某个分类授权
                        Set<String> userTypeids = skcPermissionServiceImpl.getRolesPermissionTypeIds(roleKeys,//
                                FarmPermModelEnum.FILE_VIEW, true, true);
                        if (!Collections.disjoint(typeids, userTypeids)) {
                            pops.add(FarmKnowPopEnum.FILE_VIEW.name());
                        }
                    }
                    {
                        //判断当前角色是否有某个分类授权
                        Set<String> userTypeids = skcPermissionServiceImpl.getRolesPermissionTypeIds(roleKeys,//
                                FarmPermModelEnum.FILE_DOWNLOAD, true, true);
                        if (!Collections.disjoint(typeids, userTypeids)) {
                            pops.add(FarmKnowPopEnum.FILE_DOWNLOAD.name());
                        }
                    }
                    {
                        //判断当前角色是否有某个分类授权
                        Set<String> userTypeids = skcPermissionServiceImpl.getRolesPermissionTypeIds(roleKeys,//
                                FarmPermModelEnum.KNOW_SHARE, true, true);
                        if (!Collections.disjoint(typeids, userTypeids)) {
                            pops.add(FarmKnowPopEnum.KNOW_SHARE.name());
                        }
                    }
                    if (user != null && (user.isSuperManager() || (pops.contains(FarmKnowPopEnum.EDIT.name()) && know.getCuserkey().equals(user.getLoginname())))) {
                        pops.add(FarmKnowPopEnum.DELETE.name());
                    }
                }
            }

        }
        FarmCaches.getInstance().putCacheData(cacheKey, pops, FarmCacheKeys.PERMISSION_USER_KNOW_POPS);
        return pops;
    }


    /**
     * 当前用户是否有分类管理权限
     *
     * @param typeIds
     * @return
     */
    public boolean isHashTypeManagerPop(Set<String> typeIds) {
        if (!FarmUserContextLoader.isLogin()) {
            return false;
        }
        Set<String> roles = skcPermissionServiceImpl.getTypeObjkeys(typeIds, FarmPermModelEnum.TYPE_MNG, true);
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        Set<String> userRoles = user.getRoles().stream().map(node -> node.getKey()).collect(Collectors.toSet());
        boolean isHas = FarmCollectionUtils.getIntersection(roles, userRoles).size() > 0;
        return isHas;
    }


    /**
     * 当前用户是否对传入的所有分类都具有知识发布权限
     *
     * @param typeIds 分类 ID 集合
     * @return true 表示用户对所有传入分类都有发布权限；false 表示至少有一个分类无权限
     */
    public boolean isHashAllTypeCreatPop(Set<String> typeIds) {
        // 未登录，无权限
        if (!FarmUserContextLoader.isLogin()) {
            return false;
        }
        // 空集合视为“无需权限”还是“无权限”？通常视为“无需操作”，返回 true
        if (typeIds == null || typeIds.isEmpty()) {
            return true; // 或根据业务需要返回 false
        }
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        Set<String> userRoles = user.getRoles().stream().map(node -> node.getKey()).collect(Collectors.toSet());
        // 如果用户无任何角色，直接返回 false
        if (userRoles.isEmpty()) {
            //  return false;
        }
        // 🔁 逐个检查每个分类的权限
        for (String typeId : typeIds) {
            Set<String> requiredRoles = skcPermissionServiceImpl.getTypeObjkeys(
                    Set.of(typeId),           // 每次只查一个分类
                    FarmPermModelEnum.KNOW_CREAT,
                    true
            );
            // 如果该分类不需要任何角色（开放权限），视为有权限
            if (requiredRoles == null || requiredRoles.isEmpty()) {
                continue;
            }
            // 判断用户角色与该分类所需角色是否有交集
            boolean hasPermission = !Collections.disjoint(userRoles, requiredRoles);
            if (!hasPermission) {
                return false; //只要有一个分类无权限，立即返回 false
            }
        }
        return true; // 所有分类都有权限
    }

}
