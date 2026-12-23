package org.farm2.perf.timer;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.service.impl.PerfRrunDispatchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 结果事件巡检扫描器（P5-R4c）。
 *
 * <p>单 {@link Scheduled} 方法，默认 60s 一轮（-Dperf.rrun.dispatch.scanDelayMs 覆盖，需重启）。
 * 薄壳：SYSTEM(type=9) 合成身份放入上下文、finally 清理；宽限判定与转人工全在
 * {@link PerfRrunDispatchService#scanStale()}（可注入时间参数单测，不起真定时器）。
 *
 * <p>纪律（D-R4/方案 §7.2）：巡检只把卡住的记录转人工（RSTATE=3），<b>绝不自动重发</b>；
 * 重发只能由管理员经手工重试端点（点码 135）触发。多实例无 ShedLock，转人工是幂等状态覆盖。
 *
 * @author SPL
 */
@Component
public class PerfRrunDispatchScanner {

    private static final Logger log = LoggerFactory.getLogger(PerfRrunDispatchScanner.class);

    @Autowired
    private PerfRrunDispatchService dispatchService;

    @Scheduled(fixedDelayString = "${perf.rrun.dispatch.scanDelayMs:60000}")
    public void scan() {
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(PerfScanConstants.SYSTEM_LOGIN);
        synth.setName(PerfScanConstants.SYSTEM_NAME);
        synth.setType(PerfScanConstants.SYSTEM_TYPE);//接口/系统触发
        FarmUserContextLoader.put(synth);
        try {
            int turned = dispatchService.scanStale();
            if (turned > 0) {
                log.info("R4c 巡检本轮把 {} 条卡住的结果记录转人工", turned);
            }
        } catch (Exception e) {
            log.warn("R4c 结果事件巡检本轮异常，留待下轮: {}", e.getMessage());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
