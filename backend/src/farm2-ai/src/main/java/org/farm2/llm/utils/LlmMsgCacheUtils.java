package org.farm2.llm.utils;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.utils.FarmAccessLimitUtils;
import org.farm2.llm.dto.TestMsgDto;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.commons.FarmUUID;

/**
 * 大模型接口测试对话的提示词缓存类
 */
public class LlmMsgCacheUtils {
    public static String cacheMsg(TestMsgDto msg) {
        String talkKey = FarmUUID.getUUID32();
        msg.setTalkKey(talkKey);
        msg.setUserKey(FarmUserContextLoader.getCurrentUserKey());
        FarmCaches.getInstance().putCacheData(talkKey, msg, FarmCacheKeys.TALK_MSG);
        return talkKey;
    }

    public static TestMsgDto getMsg(String talkKey) {
        TestMsgDto msg = FarmCaches.getInstance().getCacheData(talkKey, FarmCacheKeys.TALK_MSG);
        FarmCaches.getInstance().removeCacheData(talkKey, FarmCacheKeys.TALK_MSG);
        // 访问限流检查（基于用户和IP）
        FarmAccessLimitUtils.checkLimit("ai_run", msg.getUserKey());
        return msg;
    }
}
