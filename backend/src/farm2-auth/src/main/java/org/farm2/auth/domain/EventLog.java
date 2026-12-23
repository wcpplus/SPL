package org.farm2.auth.domain;

import lombok.Data;

/**事件日志 
 * @author cbtg自动生成  2025-1-8 22:28:50 
 */
@Data
public class EventLog {
    private String id;
    private String ctime;
    private String actiontype;
    private String objtype;
    private String objid;
    private String userip;
    private String userkey;
    private String ouserkey;
    private String note;
    private String subject;
    /**
     * 计划通知人数（事件携带 receiverKeys 名单的 size，不含具体人；无名单为 null）。
     * 列名 RECEIVERCOUNT 无下划线：SuperDao 反射仅 toUpperCase 不插下划线。
     * 实际送达可能因跳过本人/5 秒去重更少，以用户消息表为准。
     */
    private Integer receiverCount;
}