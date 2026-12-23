package org.farm2.perf.timer;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.service.impl.PerfDataRetainService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 数据池保留期清理扫描器（F6-5，A8 拍板独立车道）。
 *
 * <p>薄壳范式同 {@link PerfCycleStateScanner}：SYSTEM(type=9) 合成身份放入上下文、finally 清理，
 * 清理逻辑全在 {@link PerfDataRetainService}（可注入时刻单测，不起真定时器）。
 * 默认 1 小时一轮（清理是低频删除，没必要 60s 白扫），本地可用
 * -Dperf.data.retainScanDelayMs=60000 调快（需用户重启后端生效）。
 *
 * <p>多实例同跑无副作用：DELETE 谓词本身幂等，一行只会被一个实例物理删掉。
 *
 * @author SPL
 */
@Component
public class PerfDataRetainScanner {

    private static final Logger log = LoggerFactory.getLogger(PerfDataRetainScanner.class);

    @Autowired
    private PerfDataRetainService retainService;

    @Scheduled(fixedDelayString = "${perf.data.retainScanDelayMs:3600000}")
    public void scan() {
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(PerfScanConstants.SYSTEM_LOGIN);
        synth.setName(PerfScanConstants.SYSTEM_NAME);
        synth.setType(PerfScanConstants.SYSTEM_TYPE);
        FarmUserContextLoader.put(synth);
        try {
            int deleted = retainService.purgeExpired();
            if (deleted > 0) {
                log.info("F6-5 保留期扫描本轮物理删池行 {} 行", deleted);
            }
        } catch (Exception e) {
            //服务内已有逐注册行隔离，这里只兜未预期异常，保证定时线程不被杀死、下轮继续
            log.warn("F6-5 保留期扫描本轮异常，留待下轮: {}", e.getMessage());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
