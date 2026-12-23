package org.farm2.service.event;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.inter.Farm2EventHandle;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.springframework.stereotype.Service;


/**
 * 清理缓存事件
 */
@Slf4j
@Service
public class EventCacheClearHandle implements Farm2EventHandle {
    @Override
    public void handle(F2Event event) {
        if (event.getObj().getType().equals(F2EObjectT.LLM_CLIENT) && event.getAction().getType().equals(F2EActionT.REFRESH)) {
            FarmCaches.getInstance().clearCache(FarmCacheKeys.LLM_CLIENT);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.LLM_AUTO_ABLE_CLIENT);
        }
        if (event.getAction().getType().equals(F2EActionT.JOIN) || event.getAction().getType().equals(F2EActionT.JOIN_UN)) {
            //更新收藏内容
            FarmCaches.getInstance().removeBySubKey(event.getActionUserKey(), FarmCacheKeys.USER_JOIN_NUM);
            //用户收藏状态
            FarmCaches.getInstance().clearCache(FarmCacheKeys.SOCIAL_JOIN_IS);
        }
        if (event.getAction().getType().equals(F2EActionT.COMMENT)) {
            FarmCaches.getInstance().removeCacheData(event.getObj().getId(), FarmCacheKeys.SOCIAL_COMMENT_NUM);
        }
        if (event.getObj().getType().equals(F2EObjectT.KNOW) && event.getAction().getType().equals(F2EActionT.VISITE)) {
            //清理最近知识访问事件缓存
            FarmCaches.getInstance().removeBySubKey(event.getActionUserKey(), FarmCacheKeys.EVENT_USER_KNOW_VISIT);
        }
        if (event.getAction().getType().equals(F2EActionT.LOGIN) || event.getAction().getType().equals(F2EActionT.LOGOUT)) {
            //登录登出事件
            FarmCaches.getInstance().removeCacheData(event.getObj().getId(), FarmCacheKeys.USER_MENUS_APP);
            FarmCaches.getInstance().removeCacheData(event.getObj().getId(), FarmCacheKeys.USER_MENUS_FRAME);
            FarmCaches.getInstance().removeBySubKey(event.getObj().getId(), FarmCacheKeys.PERMISSION_USER_KNOW_POPS);
            FarmCaches.getInstance().removeBySubKey(event.getObj().getId(), FarmCacheKeys.USER_ROLES);
        }
        if (event.getObj().getType().equals(F2EObjectT.USER) && event.getAction().getType().equals(F2EActionT.REFRESH)) {
            //登录登出事件
            FarmCaches.getInstance().removeCacheData(event.getObj().getId(), FarmCacheKeys.USER_BY_KEY);
            FarmCaches.getInstance().removeCacheData(event.getObj().getId(), FarmCacheKeys.USER_NAME);
        }
        if (event.getObj().getType().equals(F2EObjectT.TAG) && event.getAction().getType().equals(F2EActionT.REFRESH)) {
            //刷新标签知识数量缓存
            FarmCaches.getInstance().removeCacheData(event.getObj().getId(), FarmCacheKeys.TAG_KNOW_NUM);
            //刷新标签缓存
            FarmCaches.getInstance().clearCache(FarmCacheKeys.TAG_KNOW_NUM);
        }
        if ((event.getAction().getType().equals(F2EActionT.UPDATE)
                || event.getAction().getType().equals(F2EActionT.ADD)
                || event.getAction().getType().equals(F2EActionT.DELETE))
                && event.getObj().getType().equals(F2EObjectT.KNOW)) {
            //刷新缓存知识
            String knowId = event.getObj().getId();
            FarmCaches.getInstance().removeCacheData(knowId, FarmCacheKeys.SORT_KNOW);
            FarmCaches.getInstance().removeCacheData(knowId, FarmCacheKeys.KNOW_TAGS);
            FarmCaches.getInstance().removeCacheData(knowId, FarmCacheKeys.KNOW);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.USER_KNOW_NUM);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.KNOW_NEW_IDS);
            FarmCaches.getInstance().removeCacheData(knowId, FarmCacheKeys.KNOW_TEXT);
            FarmCaches.getInstance().removeBySubKey(knowId, FarmCacheKeys.PERMISSION_USER_KNOW_POPS);
        }
        if (event.getAction().getType().equals(F2EActionT.REFRESH)
                && event.getObj().getType().equals(F2EObjectT.PERMISSION)) {
            //刷新权限缓存
            FarmCaches.getInstance().clearCache(FarmCacheKeys.PERMISSION_ROLE_TYPEIDS);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.PERMISSION_NO_PERM_TYPEIDS);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.PERMISSION_USER_KNOW_POPS);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.PERMISSION_TYPE_OBJKEYS);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.PERMISSION_NUM_BY_APP);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.PERMISSION_USER_APPS);
        }
        if (event.getAction().getType().equals(F2EActionT.REFRESH)
                && event.getObj().getType().equals(F2EObjectT.TYPE)) {
            //刷新权限缓存
            FarmCaches.getInstance().clearCache(FarmCacheKeys.TYPES_BY_PARENT_ID);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.PERMISSION_ROLE_TYPEIDS);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.PERMISSION_NO_PERM_TYPEIDS);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.TYPE);
        }
        if (event.getAction().getType().equals(F2EActionT.UPDATE_TYPE_KNOW_NUM)
                && event.getObj().getType().equals(F2EObjectT.TYPE)) {
            //刷新权限缓存
            String typeid = event.getObj().getId();
            FarmCaches.getInstance().removeCacheData(typeid, FarmCacheKeys.PERMISSION_TYPE_KNOWIDS);
        }
        if (event.getAction().getType().equals(F2EActionT.REFRESH)
                && event.getObj().getType().equals(F2EObjectT.TYPE_TAG)) {
            //刷新分类标签缓存
            FarmCaches.getInstance().clearCache(FarmCacheKeys.TYPE_TAG);
        }
    }
}
