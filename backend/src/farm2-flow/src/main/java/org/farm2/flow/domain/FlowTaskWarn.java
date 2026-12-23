package org.farm2.flow.domain;

import lombok.Data;

/**
 * 人工任务预警队列（运行时；USER_FORM 节点配置 warnHours/dueHours 时，
 * 任务派发事务内按档位各插一行，FIRETIME 为预算触发时刻）。
 * 对应表 flow_task_warn。
 *
 * <p>状态机：0待发 →（扫描器认领）1已发 /（联动作废）9取消。
 * 1/9 为只进终态，仅作审计追溯；每任务每档仅一行（uk_task_tier），
 * 即提醒每档每人只发一次，不刷屏。
 *
 * @author SPL
 */
@Data
public class FlowTaskWarn {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 状态：0待发、1已发、9取消 */
    private String state;
    private String note;
    /** 人工任务 flow_task.ID */
    private String taskkey;
    /** 流程实例 flow_instance.ID */
    private String instanceid;
    /** 人工节点 ID（审计定位用） */
    private String nodeid;
    /** 节点标题（排队时冗余，发射事件免加载图） */
    private String nodetitle;
    /** 办理人登录名（转办后旧队列作废、新任务重排） */
    private String assigneekey;
    /** 档位：WARN 临期 / DUE 超期 */
    private String tier;
    /** 触发时刻 yyyyMMddHHmmss（派发时预算落库） */
    private String firetime;
    /** 超期时刻（=CTIME+dueHours，排队时冗余；未配 due 为 NONE） */
    private String deadline;
}
