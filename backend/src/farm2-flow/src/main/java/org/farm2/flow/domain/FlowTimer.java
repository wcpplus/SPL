package org.farm2.flow.domain;

import lombok.Data;

/**
 * 定时等待队列（运行时；流程每次进入 TIMER 节点插入一行）。
 * 对应表 flow_timer。
 *
 * <p>状态机：0待触发 → 1已触发（到期认领）/ 9取消（实例停止或认领时护栏失败）。
 * 1/9 为只进终态，仅作审计追溯；同节点多次经过（环形回环）各插新行。
 *
 * @author SPL
 */
@Data
public class FlowTimer {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 状态：0待触发、1已触发、9取消 */
    private String state;
    private String note;
    /** 所属流程实例 flow_instance.ID */
    private String instanceid;
    /** 定时等待节点 ID */
    private String nodeid;
    /** 触发时间 yyyyMMddHHmmss（进节点时预算落库；列名 TRIGERTIME 无 G——设计规范避保留字 TRIGGER 的特例，
     *  字段名必须与列名逐字一致，SuperDao 按字段名生成列） */
    private String trigertime;
    /**
     * 支路标识（v0.10.0）：'NONE'=主干定时；实线边 ID=并行支路内挂起的定时。
     * 插入点显式置值；认领护栏第 3 步据此二分支路版。
     */
    private String branchedge;
}
