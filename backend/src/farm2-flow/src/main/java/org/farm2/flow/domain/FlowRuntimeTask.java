package org.farm2.flow.domain;

import lombok.Data;

/**
 * 人工任务（运行时；候选多人每人一行、任一完成其余作废——or-sign）
 * 对应表 flow_task。
 *
 * @author SPL
 */
@Data
public class FlowRuntimeTask {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1待办、2已完成、9作废 */
    private String state;
    private String note;
    /** 所属流程实例 flow_instance.ID */
    private String instanceid;
    /** 图内节点 ID */
    private String nodeid;
    /** 已废弃列（APPROVE/INPUT），插入给占位值 'INPUT' */
    private String tasktype;
    /** 办理人 userkey */
    private String assigneekey;
    /** 来源任务（转交链），无填 NONE */
    private String sourcetaskid;
    /** 空=未完成；完成时=所点按钮 value（如 1/2）；TRANSFER；VOID */
    private String decision;
    /** 处理意见（意见在表单字段里；转交备注写入此列） */
    private String comment;
    /** 完成时间 */
    private String donetime;
    /** 办理表单快照 JSON [{name,value}]（办理时刻翻译；转交/历史任务为空） */
    private String snapshot;
    /**
     * 支路标识（v0.10.0）：'NONE'=主干任务；实线边 ID=并行支路任务。
     * 插入点必须显式置值（不信列 DEFAULT——SuperDao 显式带列）；派生待办继承同一值。
     * 办理护栏据此二分支路版 casTouchBranch。
     */
    private String branchedge;
    /**
     * 会签批次键（v0.11.0）：会签节点派单时生成，同批任务（含转交/追加派生行）共享；
     * 非会签任务恒 'NONE'。插入显式置值；收口计数/作废按 MIKEY 批次收口。
     */
    private String mikey;
}
