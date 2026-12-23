package org.farm2.flow.domain;

import lombok.Data;

/**
 * 会签批次状态行（运行时；一个会签批次一行，v0.11.0）。对应表 flow_mi_batch。
 *
 * <p>并发收口协议的串行化点：办理/追加/转交首先按 MIKEY {@code FOR UPDATE} 锁本行——
 * STATE='0'（open）方可继续；收口时 0→1 CAS。后到事务获锁后见 STATE='1'（closed）
 * 即被拦截，不依赖事务快照（REPEATABLE-READ 下普通 COUNT 读旧快照曾致漏/双重收口）。
 *
 * @author SPL
 */
@Data
public class FlowMiBatch {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 所属流程实例 flow_instance.ID */
    private String instanceid;
    /** 会签节点 ID */
    private String nodeid;
    /** 批次键（flow_task.MIKEY 同值，全局唯一） */
    private String mikey;
    /** 状态：0 open（会签进行中）、1 closed（已收口；含停止时关闭） */
    private String state;
}
