package org.farm2.flow.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.flow.service.FlowBiztypeServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

/**
 * 启动期自愈：检测到 flow_biztype 为空时自动补种三行系统保留分组（入职/转正/离职）。
 * <p>
 * 用户拍板口径：种子允许禁用、禁止删除——正常运维下表永不为空，本检查是
 * "全新库未走增量 SQL / 库被手工清空"的双保险；正常路径由 versions 增量 SQL 种入。
 * 检查失败（如升级窗口期表尚未建）不影响启动，仅留 WARN。
 *
 * @author SPL
 */
@Component
@Slf4j
public class FlowBiztypeSeedInitializer implements ApplicationListener<ApplicationReadyEvent> {

    @Autowired
    private FlowBiztypeServiceInter flowBiztypeService;

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        try {
            flowBiztypeService.seedIfEmpty();
        } catch (Exception e) {
            //自愈失败不能影响启动（增量 SQL 未执行的升级窗口期查表会报错，属预期）
            log.warn("[流程业务分组] 空表自愈检查失败（若为升级窗口期表未建可忽略）: {}", e.getMessage());
        }
    }
}
