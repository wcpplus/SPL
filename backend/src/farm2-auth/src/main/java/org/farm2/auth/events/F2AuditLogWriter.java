package org.farm2.auth.events;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.domain.EventLog;
import org.farm2.auth.service.EventLogServiceInter;
import org.farm2.auth.service.EventStatsServiceInter;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.face.F2AuditWriterFace;
import org.farm2.tools.base.FarmStringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 审计事件同步写入器：AUDIT 级事件在触发线程写入事件日志，
 * 存在活动事务时审计行与业务同提交/回滚，崩溃零丢失。
 * <p>
 * 主题在写入时用事件携带数据生成（不跨表查询）；元数据（描述/参数）
 * 以独立事务写入，失败降级、不连累主表。
 */
@Slf4j
@Service
public class F2AuditLogWriter implements F2AuditWriterFace {

    @Autowired
    private EventLogServiceInter eventLogServiceImpl;
    @Autowired
    private EventStatsServiceInter eventStatsServiceImpl;
    @Autowired
    private EventLogMetaSaver eventLogMetaSaver;

    @Override
    public void writeAudit(F2Event event) {
        EventLog row = new EventLog();
        row.setObjtype(event.getObj().getType().name());
        row.setActiontype(event.getAction().getType().name());
        row.setObjid(event.getObj().getId());
        row.setUserip(event.getAction().getOperator().getIp());
        row.setUserkey(event.getActionUserKey());
        row.setOuserkey(event.getObjUserKey());
        //主题写入时定稿，保证主表180天内列表始终可展示（不依赖30天后已删的元数据）
        row.setSubject(FarmStringUtils.subString(event.getSubjectOrDefault(), 128));
        //计划通知人数：名单不入库只存规模，无名单为 null
        row.setReceiverCount(event.getReceiverKeys() == null ? null : event.getReceiverKeys().size());
        EventLog saved = eventLogServiceImpl.insertEventLogEntity(row);
        //记录到统计
        eventStatsServiceImpl.recordEventStats(saved);
        //描述与参数写元数据表（独立事务，失败降级为仅保留主题）
        eventLogMetaSaver.saveIfPresent(saved, event);
    }
}
