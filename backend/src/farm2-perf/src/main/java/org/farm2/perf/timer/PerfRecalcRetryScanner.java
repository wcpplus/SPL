package org.farm2.perf.timer;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.domain.PerfRecalcRetry;
import org.farm2.perf.service.PerfRecalcRetryServiceInter;
import org.farm2.perf.service.impl.PerfRecalcService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 重算失败自动重试扫描器（F5，D-82）。
 *
 * <p>与 {@link PerfCycleStateScanner} 独立车道：本组件异常不影响窗口开关窗主流程。
 * 到点行逐人独立处理——{@link PerfRecalcService#recalc} 是 REQUIRES_NEW 事务且 D-27 不外抛：
 * 成功路径在同事务内清队（行被物理删）；失败则行仍在，{@code applyRetryOutcome} 次数+1，
 * 5 次耗尽转待人工。单行 try/catch 隔离，本行下轮还会被捞到。
 *
 * <p>多实例安全：重试本身靠 perf_sheet.REVISION CAS 兜底，队列行的次数推进在独立事务内
 * 先查后写；两个实例同时重试同一行时，失败计数可能各涨一次（最坏提前耗尽转人工），
 * 不会产生重复算分（32 桶锁+CAS），属可接受代价。
 *
 * @author SPL
 */
@Component
public class PerfRecalcRetryScanner {
    private static final Logger log = LoggerFactory.getLogger(PerfRecalcRetryScanner.class);

    @Autowired
    private PerfRecalcRetryServiceInter retryService;
    @Autowired
    private PerfRecalcService recalcService;

    @Scheduled(fixedDelayString = "${perf.recalc.scanDelayMs:60000}")
    public void scan() {
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(PerfScanConstants.SYSTEM_LOGIN);
        synth.setName(PerfScanConstants.SYSTEM_NAME);
        synth.setType(PerfScanConstants.SYSTEM_TYPE);
        FarmUserContextLoader.put(synth);
        try {
            List<PerfRecalcRetry> dueRows = retryService.findDue();
            for (PerfRecalcRetry row : dueRows) {
                try {
                    //recalc 内部失败不外抛；成功已清队，失败留行待 applyRetryOutcome 推进
                    recalcService.recalc(row.getSheetid());
                    retryService.applyRetryOutcome(row.getId());
                } catch (Exception e) {
                    log.warn("F5 重算重试异常，留待下轮: retry={} sheet={} {}",
                            row.getId(), row.getSheetid(), e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("F5 重算重试扫描本轮异常，留待下轮: {}", e.getMessage());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
