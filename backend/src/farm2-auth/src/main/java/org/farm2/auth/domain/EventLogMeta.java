package org.farm2.auth.domain;

import lombok.Data;

/**
 * 事件日志元数据（与 farm2_auth_eventlog 1:1，短期保留）：
 * 事件描述正文与参数JSON，仅当事件携带描述/参数时存在。
 */
@Data
public class EventLogMeta {
    /**
     * 与 farm2_auth_eventlog.ID 同源
     */
    private String id;
    private String ctime;
    private String content;
    /**
     * 事件参数JSON
     */
    private String params;
}
