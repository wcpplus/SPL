package org.farm2.service.event;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.inter.Farm2EventHandle;
import org.farm2.service.impl.WebUserMsgService;
import org.farm2.social.dto.web.SkcMsgDto;
import org.farm2.social.service.EmsgEventServiceInter;
import org.farm2.social.service.UserMessageServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 事件触发消息发送任务
 */
@Slf4j
@Service
public class EventSendMessagesHandle implements Farm2EventHandle {
    @Autowired
    private UserMessageServiceInter userMessageServiceImpl;
    @Autowired
    private WebUserMsgService webUserMsgService;

    @Override
    public void handle(F2Event event) {
        java.util.List<SkcMsgDto> msgs = webUserMsgService.getEventMsgs(event);
        long start = System.currentTimeMillis();
        int sent = 0;
        for (SkcMsgDto msg : msgs) {
            //逐收件人隔离：单个收件人发送失败不连累同事件其余收件人
            try {
                userMessageServiceImpl.sendMsg(msg.getTitle(), msg.getContent(), msg.getUserKey());
                sent++;
            } catch (Exception e) {
                log.warn("事件消息发送失败，跳过该收件人继续: userKey={} event={}.{} {}",
                        msg.getUserKey(), event.getObj().getType(), event.getAction().getType(), e.getMessage());
            }
        }
        //P8-3：NOTIFY 车道耗时观测（大名单场景），零收件人不打日志免噪音
        if (!msgs.isEmpty()) {
            log.info("事件消息发送完成 event={}.{} 计划收件={} 成功={} 耗时={}ms",
                    event.getObj().getType(), event.getAction().getType(),
                    msgs.size(), sent, System.currentTimeMillis() - start);
        }
    }
}
