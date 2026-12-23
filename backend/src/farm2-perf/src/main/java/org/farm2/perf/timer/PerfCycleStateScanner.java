package org.farm2.perf.timer;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.service.PerfScanServiceInter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 绩效周期状态扫描器（F5，perf 模块首个 timer）。
 *
 * <p>单 {@link Scheduled} 方法（不抄 flow 双方法——flow 的 5s 调试通道靠数据列 DEBUG 行级过滤，
 * perf_cycle_window 无此列，双方法会在生产每 5s 真扫）；默认 60s 一轮，
 * 本地调试用 -Dperf.cycle.scanDelayMs=5000 覆盖（需重启，后端重启只能用户操作）。
 *
 * <p>本类是薄壳：SYSTEM(type=9) 合成身份放入上下文、finally 清理，四车道逻辑全在
 * {@link PerfScanServiceInter}（可注入时间参数单测，不起真定时器）。
 * 多服务器同跑无副作用：互斥由窗口/催办条件 UPDATE 认领保证。
 *
 * @author SPL
 */
@Component
public class PerfCycleStateScanner {
    private static final Logger log = LoggerFactory.getLogger(PerfCycleStateScanner.class);

    @Autowired
    private PerfScanServiceInter scanService;

    @Scheduled(fixedDelayString = "${perf.cycle.scanDelayMs:60000}")
    public void scan() {
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(PerfScanConstants.SYSTEM_LOGIN);
        synth.setName(PerfScanConstants.SYSTEM_NAME);
        synth.setType(PerfScanConstants.SYSTEM_TYPE);//接口/系统触发
        FarmUserContextLoader.put(synth);
        try {
            scanService.scanCycleLanes();
        } catch (Exception e) {
            //服务内已有单行隔离，这里只兜未预期异常，保证定时线程不被杀死、下轮继续
            log.warn("F5 周期扫描本轮异常，留待下轮: {}", e.getMessage());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
