package org.farm2.flow.service.impl;

import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowSegmentJobDao;
import org.farm2.flow.domain.FlowSegmentJob;
import org.farm2.flow.segment.FlowSegmentDispatcher;
import org.farm2.flow.service.FlowSegmentServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 自动推进作业入队：前台事务内落作业（STATE=0），注册 afterCommit 回调在事务提交后投递。
 *
 * @author SPL
 */
@Service
public class FlowSegmentServiceImpl implements FlowSegmentServiceInter {

    @Autowired
    private FlowSegmentJobDao segmentJobDao;
    @Autowired
    private FlowSegmentDispatcher dispatcher;

    @Override
    public String enqueue(String instanceid, String trigger, String boundarynode,
                          String operatorKey, String operatorName, String forwardedge,
                          String branchedge) {
        FlowSegmentJob job = new FlowSegmentJob();
        //标准审计骨架（id/ctime/etime/cuserkey/euserkey）；随后覆盖业务字段
        FarmDbFields.initInsertBean(job, FarmUserContextLoader.getCurrentUser());
        job.setState("0");//待执行
        job.setInstanceid(instanceid);
        job.setTriggertype(trigger);
        job.setBoundarynode(boundarynode);
        job.setAttemptnode(null);
        job.setAttemptedge(null);
        job.setStepno(0);
        job.setForwardedge(forwardedge == null || forwardedge.isBlank() ? "NONE" : forwardedge);
        job.setWorkertoken(null);
        job.setLeaseexpiretime(null);
        job.setNextruntime(null);//立即可认领
        job.setRetrycount(0);
        job.setReclaimcount(0);
        job.setOperatorkey(operatorKey);
        job.setOperatorname(operatorName);
        //显式置支路标识（null/空归一 NONE）：不可依赖列 DEFAULT，SuperDao 插入会显式带列
        job.setBranchedge(branchedge == null || branchedge.isBlank() ? "NONE" : branchedge);
        //活跃约束列随入队置值（v0.21 起代码维护，口径见实体注释）：活跃=实例:支路，唯一索引挡同支路第二活跃作业
        job.setActiveguard(job.getInstanceid() + ":" + job.getBranchedge());
        segmentJobDao.insert(job);

        //事务提交后才投递：回滚则作业行随之回滚、不投递；无事务同步（防御/单测）直接投递
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatcher.dispatch(job.getId());
                }
            });
        } else {
            dispatcher.dispatch(job.getId());
        }
        return job.getId();
    }
}
