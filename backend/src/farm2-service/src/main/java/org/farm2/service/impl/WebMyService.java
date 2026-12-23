package org.farm2.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.social.service.SocialJoinServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 处理我的知识相关的服务
 */
@Component
@Slf4j
public class WebMyService {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SocialJoinServiceInter socialJoinServiceImpl;

    /**
     * 获得我的知识数量
     *
     * @return
     */
    public int getMyKnowNum(boolean isCache) {
        if (!FarmUserContextLoader.isLogin()) {
            throw new RuntimeException("当前用户未登录");
        }
        return FarmCaches.getInstance().getCacheData(FarmUserContextLoader.getCurrentUserKey(), FarmCacheKeys.USER_KNOW_NUM, new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                return skcKnowServiceImpl.getUserKnowNum(key);
            }
        }, isCache);
    }

    /**
     * 获得我收藏的标签数量
     *
     * @return
     */
    public int getMyJoinNum(F2EObjectT model, boolean isCache) {
        if (!FarmUserContextLoader.isLogin()) {
            throw new RuntimeException("当前用户未登录");
        }
        return FarmCaches.getInstance().getCacheData(FarmCaches.getKey(FarmUserContextLoader.getCurrentUserKey(), model.name()),
                FarmCacheKeys.USER_JOIN_NUM, new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                return socialJoinServiceImpl.getJoinNum(FarmUserContextLoader.getCurrentUserKey(), model);
            }
        }, isCache);
    }

    /**
     * 获得我的待审核知识|或审核任务数量
     *
     * @return
     */
}
