package org.farm2.service.event;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.social.domain.EmsgEvent;
import org.farm2.social.service.EmsgEventServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 启动期检查合同到期提醒规则是否已配置（v0.16.0 合同台账；照 FlowNotifyConfigChecker 模式，
 * 因 EmsgEventServiceInter 在 farm2-social，farm2-hr 无此依赖，检查器落 farm2-service）。
 * <p>
 * 不种系统默认规则，仅在缺失时打显式 WARN，把"规则未配→提醒静默"这一隐性依赖变成可见信号。
 * 接收人建议：员工本人选「对象作者」（事件 objectOwner=合同员工），HR 侧添加指定角色接收人。
 *
 * @author SPL
 */
@Component
@Slf4j
public class ContractNotifyConfigChecker implements ApplicationListener<ApplicationReadyEvent> {

    @Autowired
    private EmsgEventServiceInter emsgEventService;

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        try {
            List<EmsgEvent> rules = emsgEventService.getEmsgEvents(DataQuery.getInstance()
                    .addRule(new DBRule("STATE", "1", "="))
                    .addRule(new DBRule("OBJECTTYPE", F2EObjectT.CONTRACT.name(), "=")));
            if (rules.stream().noneMatch(r -> F2EActionT.EXPIRE.name().equals(r.getActiontype()))) {
                log.warn("[合同提醒] 未检测到 CONTRACT.EXPIRE 的启用规则。"
                        + "合同到期提醒（T-60/T-30）经事件触发，请在「事件消息注册」中配置："
                        + "接收人选「对象作者」可提醒员工本人，另可添加指定角色接收人提醒 HR。"
                        + "未配置前到期提醒不会发送。");
            }
        } catch (Exception e) {
            //检查本身不能影响启动
            log.debug("[合同提醒] 规则配置检查失败: {}", e.getMessage());
        }
    }
}
