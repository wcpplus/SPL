package org.farm2.service.utils;

import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.commons.FarmUUID;

import java.util.ArrayList;

/**
 * 缓存对话消息
 */
public class FarmAIMsgCacheUtils {

    public static String cacheMsg(AiMsgDto msg) {
        String id = FarmUUID.getUUID32();
        msg.setId(id);
        msg.setUserContext(FarmUserContextLoader.getCurrentUser());
        FarmCaches.getInstance().putCacheData(id, msg, FarmCacheKeys.TALK_MSG);
        return id;
    }

    public static AiMsgDto getMsg(String msgId) {
        AiMsgDto msg = FarmCaches.getInstance().getCacheData(msgId, FarmCacheKeys.TALK_MSG);
        if (msg != null && msg.getHistoryIds() != null) {
            for (String hisId : msg.getHistoryIds()) {
                AiMsgDto hisMsg = FarmCaches.getInstance().getCacheData(hisId, FarmCacheKeys.TALK_MSG);
                if (msg.getHistoryMsgs() == null) {
                    msg.setHistoryMsgs(new ArrayList<>());
                }
                if (hisMsg != null) {
                    msg.getHistoryMsgs().add(hisMsg);
                }
            }
        }
        return msg;
    }
}
