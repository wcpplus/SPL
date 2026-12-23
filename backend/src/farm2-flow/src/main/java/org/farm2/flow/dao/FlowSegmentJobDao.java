package org.farm2.flow.dao;

import org.farm2.base.db.SuperDao;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.tools.time.FarmTimeTool;
import org.farm2.flow.domain.FlowSegmentJob;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 流程自动推进作业。
 *
 * @author SPL
 */
@Repository
public class FlowSegmentJobDao extends SuperDao {
    @Autowired
    private FlowSegmentJobMapper flowSegmentJobMapper;
    private static final String TABLE_NAME = "FLOW_SEGMENT_JOB";
    private static final String PRIMARY_KEY = "ID";

    public void insert(FlowSegmentJob entity) {
        insert(flowSegmentJobMapper, entity, TABLE_NAME, PRIMARY_KEY);
    }

    public FlowSegmentJob findById(String id) {
        return flowSegmentJobMapper.findById(TABLE_NAME, id);
    }

    /** 认领（0→1）；返回 1=认领成功，0=已被他人认领/未到时刻 */
    public int claim(String id, String now, String token, String lease, String euserkey) {
        return flowSegmentJobMapper.claim(TABLE_NAME, id, now, token, lease, euserkey);
    }

    /** ENTER 步登记；返回 1=持凭证成功，0=租约已失（调用方抛 StaleLeaseException） */
    public int enterStep(String id, String now, String euserkey, String token,
                         String attemptnode, String attemptededge, int stepno, String lease) {
        return flowSegmentJobMapper.enterStep(TABLE_NAME, id, now, euserkey, token,
                attemptnode, attemptededge, stepno, lease);
    }

    /** FINISH 步登记（forwardedge=NONE 正常 / 边ID 短路）；0=租约已失 */
    public int finishStep(String id, String now, String euserkey, String token, String forwardedge) {
        return flowSegmentJobMapper.finishStep(TABLE_NAME, id, now, euserkey, token, forwardedge);
    }

    /** 段结束置完成；0=租约已失（边界事务随 FINISH 回滚） */
    public int done(String id, String now, String euserkey, String token) {
        return flowSegmentJobMapper.done(TABLE_NAME, id, now, euserkey, token);
    }

    /** 作业置失败 */
    public int markFailed(String id, String now, String euserkey, String reason) {
        return flowSegmentJobMapper.markFailed(TABLE_NAME, id, now, euserkey, reason);
    }

    /** 系统性异常重排队（保留段内进度）；0=作业已被处置 */
    public int requeue(String id, String now, String euserkey, String token,
                       String nextruntime, int retrycount, String reason) {
        return flowSegmentJobMapper.requeue(TABLE_NAME, id, now, euserkey, token,
                nextruntime, retrycount, reason);
    }

    /** 扫描器回收超时租约（回收次数 +1）；返回 1=回收成功 */
    public int reclaimLease(String id, String now, String euserkey, int reclaimcount) {
        return flowSegmentJobMapper.reclaimLease(TABLE_NAME, id, now, euserkey, reclaimcount);
    }

    /** 认领阶段失败（作业仍 STATE=0）：记录原因/次数并退避；返回 1=记录成功 */
    public int noteClaimFailure(String id, String now, String euserkey,
                                String nextruntime, int retrycount, String reason) {
        return flowSegmentJobMapper.noteClaimFailure(TABLE_NAME, id, now, euserkey,
                nextruntime, retrycount, reason);
    }

    /** 到期待执行作业（一批） */
    public List<FlowSegmentJob> findDue(String now, int limit) {
        return flowSegmentJobMapper.findDue(TABLE_NAME, now, limit);
    }

    /** 租约超时的执行中作业（一批） */
    public List<FlowSegmentJob> findStale(String now, int limit) {
        return flowSegmentJobMapper.findStale(TABLE_NAME, now, limit);
    }

    /** 实例活跃作业计数（processing 口径） */
    public int countActiveByInstance(String instanceid) {
        return flowSegmentJobMapper.countActiveByInstance(TABLE_NAME, instanceid);
    }

    /** 实例活跃作业批量失败（停止用）；返回置失败行数，终态不动 */
    public int markFailedByInstance(String instanceid, String reason) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String now = FarmTimeTool.getTimeDate14();
        return flowSegmentJobMapper.markFailedByInstance(TABLE_NAME, instanceid, reason,
                now, user == null ? null : user.getLoginname());
    }

    /** 实例某支路的活跃作业（定时认领支路版不变量检查） */
    public List<FlowSegmentJob> findActiveByInstanceAndBranch(String instanceid, String branchedge) {
        return flowSegmentJobMapper.findActiveByInstanceAndBranch(
                TABLE_NAME, instanceid, branchedge);
    }

    /** 实例最近一条作业（无则 null） */
    public FlowSegmentJob findLatestByInstance(String instanceid) {
        return flowSegmentJobMapper.findLatestByInstance(TABLE_NAME, instanceid);
    }

    /** 删除实例下全部作业（试运行清理/实例删除级联） */
    public void deleteByInstance(String instanceid) {
        flowSegmentJobMapper.delete(TABLE_NAME,
                List.of(new org.farm2.tools.db.commons.DBRule("INSTANCEID", instanceid, "=")));
    }
}
