package org.farm2.flow.domain;

import lombok.Data;

/**
 * 流程自动推进作业（运行时；以人工节点把流程切成"执行段"，一次提交入一条）。
 * 对应表 flow_segment_job。
 *
 * <p>段内逐节点走 ENTER→执行→FINISH 步协议：{@link #attemptnode} 非空表示该节点
 * ENTER 已提交、FINISH 未提交（崩溃后据此重放）；{@link #workertoken} 是认领租约凭证。
 *
 * @author SPL
 */
@Data
public class FlowSegmentJob {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 作业状态：0待执行、1执行中、2完成、3失败 */
    private String state;
    private String note;
    /** 所属流程实例 flow_instance.ID */
    private String instanceid;
    /** 入队触发：START/COMPLETE/TESTACTION（列名 TRIGGERTYPE，避开 MySQL 保留字 TRIGGER） */
    private String triggertype;
    /** 段起点边界节点 ID */
    private String boundarynode;
    /** 正在执行的节点（非空=FINISH 未提交、需重放）；完成清空 */
    private String attemptnode;
    /** 进入 attemptnode 的连线 ID */
    private String attemptedge;
    /** 段内已 ENTER 步数 */
    private Integer stepno;
    /** 待优先消费的短路/失败边（NONE=无） */
    private String forwardedge;
    /** 认领 worker 凭证 */
    private String workertoken;
    /** 认领租约到期时刻 */
    private String leaseexpiretime;
    /** 最早可认领时刻（空=立即可） */
    private String nextruntime;
    /** 系统性异常重试次数 */
    private Integer retrycount;
    /** 租约超时回收次数 */
    private Integer reclaimcount;
    /** 最近失败原因 */
    private String lastfailreason;
    /** 触发操作人 KEY（worker 建合成上下文用） */
    private String operatorkey;
    /** 触发操作人姓名 */
    private String operatorname;
    /**
     * 支路标识（v0.10.0）：'NONE'=主干作业；实线边 ID=并行支路作业（插入点必须显式置值，
     * 不得依赖 MyBatis 缺省——显式 NULL 会绕过列 DEFAULT 'NONE'）。
     * 对应列 BRANCHEDGE；与 flow_task/flow_timer 同口径，ACTIVEGUARD 唯一索引据此约束。
     */
    private String branchedge;
    /**
     * 活跃约束列（v0.10.0 引入时为 STORED 生成列；v0.21 起改普通列由代码维护，
     * 解决 Navicat 整库导出回放报 3105、客户环境工具不可控的维护摩擦）：
     * 活跃（STATE 0/1）= INSTANCEID:BRANCHEDGE，唯一索引 uk_flow_segment_job_active
     * 据此保证每(实例,支路)至多一个活跃作业；终态（2/3）必须置 NULL 不占唯一位。
     * 维护口径：入队（STATE=0）由 FlowSegmentServiceImpl.enqueue 置值；终态语句
     * done/markFailed/markFailedByInstance 在 SET 子句显式置 NULL；活跃流转
     * （claim/enterStep/finishStep/requeue/reclaimLease/noteClaimFailure）不动本列。
     */
    private String activeguard;
}
