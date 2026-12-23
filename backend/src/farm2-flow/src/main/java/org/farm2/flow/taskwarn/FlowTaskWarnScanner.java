package org.farm2.flow.taskwarn;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowTaskWarnDao;
import org.farm2.flow.domain.FlowTaskWarn;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 人工任务预警扫描器（v0.18.0 SLA）：捞 STATE=0 到点行（findDue 已含
 * 任务在办+实例运行+DEBUG='0' 三重过滤，试运行实例不预警——试运行验证用小数时长快进），
 * 交认领服务原子认领发事件。
 *
 * <p>多服务器部署每台都跑无副作用（互斥由 flow_task_warn 条件 UPDATE 认领保证）。
 * 扫描器线程无请求上下文，统一建立 SYSTEM 合成身份供认领事务内留痕/审计。
 *
 * @author SPL
 */
@Component
public class FlowTaskWarnScanner {
    private static final Logger log = LoggerFactory.getLogger(FlowTaskWarnScanner.class);

    @Autowired
    private FlowTaskWarnDao warnDao;
    @Autowired
    private FlowTaskWarnServiceInter warnService;

    /** 单通道：正式实例（DEBUG=0），默认 60s */
    @Scheduled(fixedDelayString = "${flow.taskwarn.scanDelayMs:60000}")
    public void scan() {
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname("SYSTEM");
        synth.setName("系统");
        synth.setType("9");//接口/系统触发
        FarmUserContextLoader.put(synth);
        try {
            for (FlowTaskWarn due : warnDao.findDue(FlowTaskWarnConstants.SCAN_BATCH)) {
                try {
                    warnService.claimAndFire(due);
                } catch (Exception e) {
                    //单行异常隔离：不影响后续到点行认领（本行下次扫描还会捞到）
                    log.warn("预警认领异常，留待下次扫描: warn={} {}",
                            due.getId(), e.getMessage());
                }
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
