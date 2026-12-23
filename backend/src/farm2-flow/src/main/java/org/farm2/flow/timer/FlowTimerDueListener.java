package org.farm2.flow.timer;

import org.farm2.flow.dao.FlowTimerDao;
import org.farm2.flow.domain.FlowTimer;
import org.farm2.flow.service.FlowTimerServiceInter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 定时到期事件监听：事务提交后立即认领推进（独立 bean——
 * 认领服务 claimAndEnqueue 是 @Transactional，经接口代理调用才开新事务）。
 *
 * @author SPL
 */
@Component
public class FlowTimerDueListener {
    private static final Logger log = LoggerFactory.getLogger(FlowTimerDueListener.class);

    @Autowired
    private FlowTimerDao timerDao;
    @Autowired
    private FlowTimerServiceInter timerService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTimerDue(FlowTimerDueEvent event) {
        try {
            FlowTimer due = timerDao.findById(event.getTimerId());
            //可能已被 60s 扫描器抢先认领/取消：claim 0 行自然跳过
            if (due != null) {
                timerService.claimAndEnqueue(due);
            }
        } catch (Exception e) {
            //兜底不炸调用方：本行仍在扫描器队列里，60s 内由扫描器接管
            log.warn("定时到期事件立即认领失败，等待扫描器兜底: timer={} {}",
                    event.getTimerId(), e.getMessage());
        }
    }
}
