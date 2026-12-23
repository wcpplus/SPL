package org.farm2.flow.segment;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowSegmentJobDao;
import org.farm2.flow.domain.FlowSegmentJob;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 自动推进作业扫描器（@Scheduled，默认 15s）：
 * <ol>
 *   <li>投递到期待执行作业（STATE=0）——线程池满 / afterCommit 丢失等的最终兜底；</li>
 *   <li>回收租约超时的执行中作业（STATE=1）：回 0 立即重投，回收次数 +1（不计重试）；
 *       回收超上限（handler 可能永久挂起）置失败。</li>
 * </ol>
 * 多服务器部署每台都跑无副作用（互斥由认领 UPDATE 保证）。
 *
 * @author SPL
 */
@Component
public class FlowSegmentJobScanner {

    @Autowired
    private FlowSegmentJobDao jobDao;
    @Autowired
    private FlowSegmentDispatcher dispatcher;
    @Autowired
    private org.farm2.flow.engine.FlowEngine engine;

    @Scheduled(fixedDelayString = "${flow.segment.scanDelayMs:15000}")
    public void scan() {
        String now = FlowSegmentConstants.now14();
        for (FlowSegmentJob job : jobDao.findDue(now, FlowSegmentConstants.SCAN_BATCH)) {
            dispatcher.dispatch(job.getId());
        }
        for (FlowSegmentJob job : jobDao.findStale(now, FlowSegmentConstants.SCAN_BATCH)) {
            reclaim(job, now);
        }
    }

    /** 回收超时租约并立即重投；超回收上限置失败 */
    private void reclaim(FlowSegmentJob job, String now) {
        int reclaim = (job.getReclaimcount() == null ? 0 : job.getReclaimcount()) + 1;
        if (reclaim > FlowSegmentConstants.RECLAIM_MAX) {
            String reason = "自动处理租约回收超限（节点执行可能永久挂起）";
            //建合成上下文以满足留痕骨架 NOT NULL 字段
            FarmUserContext synth = new FarmUserContext();
            synth.setLoginname(job.getOperatorkey());
            synth.setName(job.getOperatorname());
            synth.setType("9");
            FarmUserContextLoader.put(synth);
            try {
                engine.failInstanceForSegment(job, reason);
                jobDao.markFailed(job.getId(), now, job.getOperatorkey(), reason);
            } finally {
                SecurityContextHolder.clearContext();
            }
            return;
        }
        //1→0（0 行=租约已被其它处理改变）；成功即立即投递
        if (jobDao.reclaimLease(job.getId(), now, job.getOperatorkey(), reclaim) == 1) {
            dispatcher.dispatch(job.getId());
        }
    }
}
