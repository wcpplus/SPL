package org.farm2.flow.timer;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowTimerDao;
import org.farm2.flow.domain.FlowTimer;
import org.farm2.flow.service.FlowTimerServiceInter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 定时等待扫描器：捞 STATE=0 到点行，交认领服务原子认领入队。
 *
 * <p>两条 @Sacheduled 分频率（v0.12.0，配合秒级延时的试运行快进测试）：
 * <ul>
 *   <li>{@link #scan} 正式实例，默认 60s；</li>
 *   <li>{@link #scanTest} 试运行(DEBUG=1)实例，默认 5s，让"秒"单位延时快速验证。</li>
 * </ul>
 *
 * <p>多服务器部署每台都跑无副作用（互斥由 flow_timer 条件 UPDATE 认领保证）。
 * 扫描器线程无请求上下文，统一建立 SYSTEM 合成身份供认领事务内留痕/审计。
 *
 * @author SPL
 */
@Component
public class FlowTimerScanner {
    private static final Logger log = LoggerFactory.getLogger(FlowTimerScanner.class);

    /** 正式实例 DEBUG 标记（FLOW_INSTANCE.DEBUG='0'） */
    private static final String DEBUG_OFF = "0";
    /** 试运行实例 DEBUG 标记 */
    private static final String DEBUG_ON = "1";

    @Autowired
    private FlowTimerDao timerDao;
    @Autowired
    private FlowTimerServiceInter timerService;

    /** 正式实例扫描（默认 60s） */
    @Scheduled(fixedDelayString = "${flow.timer.scanDelayMs:60000}")
    public void scan() {
        doScan(DEBUG_OFF);
    }

    /** 试运行实例扫描（默认 5s；供秒级延时快进测试） */
    @Scheduled(fixedDelayString = "${flow.timer.scanDelayMs.debug:5000}")
    public void scanTest() {
        doScan(DEBUG_ON);
    }

    private void doScan(String debug) {
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(FlowTimerConstants.SYSTEM_KEY);
        synth.setName(FlowTimerConstants.SYSTEM_NAME);
        synth.setType("9");//接口/系统触发
        FarmUserContextLoader.put(synth);
        try {
            for (FlowTimer due : timerDao.findDue(FlowTimerConstants.SCAN_BATCH, debug)) {
                try {
                    timerService.claimAndEnqueue(due);
                } catch (Exception e) {
                    //单行异常隔离：不影响后续到点行认领（本行下次扫描还会捞到）
                    log.warn("定时认领异常，留待下次扫描: timer={} {}",
                            due.getId(), e.getMessage());
                }
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
