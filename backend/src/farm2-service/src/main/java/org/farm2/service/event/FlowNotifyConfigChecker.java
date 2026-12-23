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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 启动期检查工作流通知规则是否已配置（v0.9.0 起工作流通知改走事件，不再有内置通知）。
 * <p>
 * 不种系统默认规则（访问类事件会造成通知轰炸），仅在缺失时打显式 WARN，
 * 把"规则未配→通知静默"这一隐性依赖变成可见信号。
 *
 * @author SPL
 */
@Component
@Slf4j
public class FlowNotifyConfigChecker implements ApplicationListener<ApplicationReadyEvent> {

    @Autowired
    private EmsgEventServiceInter emsgEventService;

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        try {
            List<EmsgEvent> rules = emsgEventService.getEmsgEvents(DataQuery.getInstance()
                    .addRule(new DBRule("STATE", "1", "="))
                    .addRule(new DBRule("OBJECTTYPE", F2EObjectT.FLOW_INSTANCE.name(), "=")));
            Set<String> configured = new HashSet<>();
            for (EmsgEvent rule : rules) {
                configured.add(rule.getActiontype());
            }
            String missing = missingActions(configured);
            if (!missing.isEmpty()) {
                log.warn("[工作流通知] 未检测到 FLOW_INSTANCE 的启用规则（缺少: {}）。"
                                + "工作流通知已改为事件触发，请在「事件消息注册」中配置："
                                + "WAIT_USER/FINISH 接收人选「事件触发者」并绑定接收人，"
                                + "STOP/ABORT 接收人选「对象作者」（ABORT 可另指定管理员角色介入）。"
                                + "未配置前相关通知不会发送。",
                        missing);
            }
        } catch (Exception e) {
            //检查本身不能影响启动
            log.debug("[工作流通知] 规则配置检查失败: {}", e.getMessage());
        }
    }

    private String missingActions(Set<String> configured) {
        List<String> missing = new java.util.ArrayList<>();
        if (!configured.contains(F2EActionT.WAIT_USER.name())) {
            missing.add(F2EActionT.WAIT_USER.name());
        }
        if (!configured.contains(F2EActionT.STOP.name())) {
            missing.add(F2EActionT.STOP.name());
        }
        if (!configured.contains(F2EActionT.FINISH.name())) {
            missing.add(F2EActionT.FINISH.name());
        }
        if (!configured.contains(F2EActionT.ABORT.name())) {
            missing.add(F2EActionT.ABORT.name());
        }
        return String.join("、", missing);
    }
}
