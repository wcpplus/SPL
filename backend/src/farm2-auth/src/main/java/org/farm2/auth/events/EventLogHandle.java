package org.farm2.auth.events;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.domain.EventLog;
import org.farm2.auth.service.EventLogServiceInter;
import org.farm2.auth.service.EventStatsServiceInter;
import org.farm2.base.event.EventDefinition;
import org.farm2.base.event.EventKey;
import org.farm2.base.event.EventLevel;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.registry.EventDefinitionRegistry;
import org.farm2.tools.base.FarmStringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class EventLogHandle implements org.farm2.base.event.inter.Farm2EventHandle {
    @Autowired
    private EventLogServiceInter eventLogServiceImpl;
    @Autowired
    private EventStatsServiceInter eventStatsServiceImpl;
    @Autowired
    private EventLogMetaSaver eventLogMetaSaver;

    @Override
    public void handle(F2Event event) {
        //AUDIT 级事件已在业务事务内同步写入，这里不重复落库
        if (event.isAuditWritten()) {
            return;
        }
        EventDefinition definition = EventDefinitionRegistry.get(
                new EventKey(event.getObj().getType(), event.getAction().getType()));
        //瞬态事件不落日志
        if (definition != null && definition.getLevel() == EventLevel.EPHEMERAL) {
            return;
        }
        EventLog log = new EventLog();
        log.setObjtype(event.getObj().getType().name());
        log.setActiontype(event.getAction().getType().name());
        log.setObjid(event.getObj().getId());
        log.setUserip(event.getAction().getOperator().getIp());
        log.setUserkey(event.getActionUserKey());
        log.setSubject(FarmStringUtils.subString(event.getSubjectOrDefault(), 128));
        log.setOuserkey(event.getObjUserKey());
        //计划通知人数：名单不入库只存规模，无名单为 null
        log.setReceiverCount(event.getReceiverKeys() == null ? null : event.getReceiverKeys().size());
        EventLog saved = eventLogServiceImpl.insertEventLogEntity(log);
        //记录到统计
        eventStatsServiceImpl.recordEventStats(saved);
        //描述/参数写元数据表（独立事务，失败降级）
        eventLogMetaSaver.saveIfPresent(saved, event);
    }
}
