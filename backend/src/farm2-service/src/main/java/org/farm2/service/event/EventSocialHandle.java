package org.farm2.service.event;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.inter.Farm2EventHandle;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.social.service.SocialCommentServiceInter;
import org.farm2.social.service.SocialInfoServiceInter;
import org.farm2.social.service.SocialJoinServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.commons.FarmUUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 创建附件索引
 */
@Slf4j
@Service
public class EventSocialHandle implements Farm2EventHandle {
    @Autowired
    private SocialCommentServiceInter socialCommentServiceImpl;
    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private SocialInfoServiceInter socialInfoServiceImpl;
    @Autowired
    private SocialJoinServiceInter socialJoinServiceImpl;
    @Override
    public void handle(F2Event event) {
        {//记录知识访问
            if (event.getObj().getType().equals(F2EObjectT.KNOW) && event.getAction().getType().equals(F2EActionT.VISITE)) {
                //判断是否有用户
                String userkey = FarmUserContextLoader.getCurrentUserKey();
                if (StringUtils.isBlank(userkey)) {
                    userkey = FarmUUID.getUUID32();
                }
                String cacheKey = userkey + "KNOW_VISITE" + event.getObj().getId() + "_" + "VISITE";
                if (!FarmCaches.getInstance().isCacheData(cacheKey, FarmCacheKeys.SOCIAL_REPEAT_CHECK)) {
                    socialInfoServiceImpl.addVisitNum(F2EObjectT.KNOW, event.getObj().getId(), 1);
                    FarmCaches.getInstance().putCacheData(cacheKey, "NONE", FarmCacheKeys.SOCIAL_REPEAT_CHECK);
                }
                //取出ip
            }
        }
    }
}
