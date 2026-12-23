package org.farm2.flow.service;

/**
 * 流程自动推进作业入队服务。
 *
 * @author SPL
 */
public interface FlowSegmentServiceInter {

    /** 主干入队（支路标识缺省 NONE）；v0.10.0 前存量调用点一律走此签名 */
    default String enqueue(String instanceid, String trigger, String boundarynode,
                           String operatorKey, String operatorName, String forwardedge) {
        return enqueue(instanceid, trigger, boundarynode, operatorKey, operatorName,
                forwardedge, "NONE");
    }

    /**
     * 入队一条自动推进作业（加入调用方前台事务；事务提交后投递，回滚则不投递）。
     *
     * @param instanceid   流程实例 ID
     * @param trigger      入队触发：START / COMPLETE / TESTACTION / JOIN（v0.10.0 汇合续跑）
     * @param boundarynode 段起点边界节点 ID
     * @param operatorKey  触发操作人 KEY（worker 据此建合成用户上下文）
     * @param operatorName 触发操作人姓名（留痕冗余）
     * @param forwardedge  入队即待消费的连线（NONE=从边界节点正常选路；FAIL 决策传失败边）
     * @param branchedge   支路标识：NONE=主干；实线边 ID=并行支路（fork 激活的支路作业）
     * @return 作业 ID
     */
    String enqueue(String instanceid, String trigger, String boundarynode,
                   String operatorKey, String operatorName, String forwardedge,
                   String branchedge);
}
