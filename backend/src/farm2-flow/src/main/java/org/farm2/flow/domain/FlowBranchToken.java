package org.farm2.flow.domain;

import lombok.Data;

/**
 * 并行支路令牌（运行时；fork 激活时每条实线支路插一行，v0.10.0）。
 * 对应表 flow_branch。
 *
 * <p>状态机：0 进行中（支路游标随支路推进更新） → 1 已到达 join（到达三段式置位；
 * join 推进后保留为审计终态，不参与后续计数）/ 9 作废（实例停止）。
 *
 * <p>计数口径：join 等待集 = (INSTANCEID, JOINNODEID, STATE='0')——按"本轮激活的
 * 实线支路"计数（Camunda 7 式令牌计数包容汇聚）；块重入（join 之后退回重新走 fork）
 * 时上一轮令牌已 '1'，不参与新轮计数。
 *
 * @author SPL
 */
@Data
public class FlowBranchToken {
    private String id;
    private String ctime;
    private String etime;
    private String euserkey;
    private String cuserkey;
    /** 状态：0 进行中、1 已到达 join、9 作废 */
    private String state;
    private String note;
    /** 所属流程实例 flow_instance.ID */
    private String instanceid;
    /** fork 节点 ID（实线出边源，溯源用；计数按 JOINNODEID） */
    private String splitnodeid;
    /** 激活的实线边 ID（BRANCHEDGE 同值：任务/作业/定时的支路标识） */
    private String edgeid;
    /** 汇聚节点 ID（计数键） */
    private String joinnodeid;
    /** 支路游标：支路当前停驻节点（支路 enterNode 更新此列，不动实例游标） */
    private String currentnodeid;
}
