package org.farm2.perf.timer;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.service.impl.PerfPublishService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 绩效自动发布扫描器（P5-R4a，详设 §13.2）。
 *
 * <p>单 {@link Scheduled} 方法，默认 60s 一轮（本地调试用 -Dperf.publish.scanDelayMs=5000 覆盖，需重启）。
 * 本类是薄壳：SYSTEM(type=9) 合成身份放入上下文、finally 清理，候选捞取与单行隔离全在
 * {@link PerfPublishService#scanDuePublishes()}（可注入时间参数单测，不起真定时器）。
 *
 * <p>多服务器同跑无副作用：互斥由周期行 X 锁 + publishCycle 条件 UPDATE（CSTATE='6' 谓词）保证，
 * 手动与扫描器并发、双实例并发都只发布一次，败者 0 行幂等返回。无扫描器管理界面/总开关（D-R4-6）。
 *
 * @author SPL
 */
@Component
public class PerfPublishScanner {

    private static final Logger log = LoggerFactory.getLogger(PerfPublishScanner.class);

    @Autowired
    private PerfPublishService publishService;

    @Scheduled(fixedDelayString = "${perf.publish.scanDelayMs:60000}")
    public void scan() {
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(PerfScanConstants.SYSTEM_LOGIN);
        synth.setName(PerfScanConstants.SYSTEM_NAME);
        synth.setType(PerfScanConstants.SYSTEM_TYPE);//接口/系统触发
        FarmUserContextLoader.put(synth);
        try {
            int published = publishService.scanDuePublishes();
            if (published > 0) {
                log.info("R4a 自动发布本轮完成 {} 个周期", published);
            }
        } catch (Exception e) {
            //服务内已有单行隔离，这里只兜未预期异常，保证定时线程不被杀死、下轮继续
            log.warn("R4a 自动发布扫描本轮异常，留待下轮: {}", e.getMessage());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
