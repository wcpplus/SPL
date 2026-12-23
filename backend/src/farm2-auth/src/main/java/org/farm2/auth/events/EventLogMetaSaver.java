package org.farm2.auth.events;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.domain.EventLog;
import org.farm2.auth.service.EventLogMetaServiceInter;
import org.farm2.base.event.F2Event;
import org.farm2.tools.json.FarmJsons;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 事件元数据保存：同步审计写入与异步日志写入两条路径共用。
 * 仅当事件携带描述/参数时保存；元数据以独立事务写入，失败降级、不连累主表。
 */
@Slf4j
@Component
public class EventLogMetaSaver {

    @Autowired
    private EventLogMetaServiceInter eventLogMetaServiceImpl;

    public void saveIfPresent(EventLog saved, F2Event event) {
        List<?> params = event.getParams();
        boolean hasMeta = event.getContent() != null || (params != null && !params.isEmpty());
        if (!hasMeta) {
            return;
        }
        try {
            String paramsJson = params == null ? null : FarmJsons.toJson(params);
            eventLogMetaServiceImpl.saveMeta(saved.getId(), saved.getCtime(), event.getContent(), paramsJson);
        } catch (Exception e) {
            log.error("事件元数据写入失败，已降级，事件日志ID:{}", saved.getId(), e);
        }
    }
}
