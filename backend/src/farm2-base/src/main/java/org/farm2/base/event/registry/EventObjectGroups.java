package org.farm2.base.event.registry;

import org.farm2.base.event.EventGroup;
import org.farm2.base.event.enums.F2EObjectT;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * 事件对象 → 业务分组 的归属表（对象分组元数据唯一登记处）。
 * <p>
 * 枚举只承载稳定身份码，分组等元数据在此登记；新增对象类型必须在此归入一个分组。
 */
public final class EventObjectGroups {

    private static final Map<F2EObjectT, EventGroup> GROUPS;

    static {
        Map<F2EObjectT, EventGroup> map = new EnumMap<>(F2EObjectT.class);
        //员工与组织
        map.put(F2EObjectT.USER, EventGroup.EMP_ORG);
        map.put(F2EObjectT.ORG, EventGroup.EMP_ORG);
        map.put(F2EObjectT.CONTRACT, EventGroup.EMP_ORG);//v0.16.0 合同台账（到期提醒）
        //考勤管理：开放平台接入层拉取的第三方打卡流水（v0.0.6 farm2-openplatform）
        map.put(F2EObjectT.OPEN_PLATFORM, EventGroup.ATTENDANCE);
        //薪酬绩效：目标实质变更（v0.0.6 farm2-perf；2026-10-30 P2-35 补归属——
        //TARGET.UPDATE 早已登记且在发射，漏分组导致消息规则/工作流选择器静默不可见）
        map.put(F2EObjectT.TARGET, EventGroup.PAY_PERF);
        //F5 扫描器事件（v0.0.6 farm2-perf）：漏归组会在消息规则配置页静默不可见（TARGET.UPDATE 前科）
        map.put(F2EObjectT.PERF_CYCLE, EventGroup.PAY_PERF);
        map.put(F2EObjectT.PERF_TASK, EventGroup.PAY_PERF);
        map.put(F2EObjectT.PERF_VALUE, EventGroup.PAY_PERF);
        //R3 申诉五身份（v0.0.7 起发送；R3c 补归组——漏组同 TARGET.UPDATE 前科，消息规则配置页静默不可见）
        map.put(F2EObjectT.PERF_APPEAL, EventGroup.PAY_PERF);
        //R4c 结果规则命中七身份（v0.0.9；漏归组会致级联目录哑火，消息规则配置页不可选）
        map.put(F2EObjectT.PERF_RESULT, EventGroup.PAY_PERF);
        //P8-4 点评面谈任务（漏归组同 TARGET.UPDATE 前科：消息规则配置页静默不可见）
        map.put(F2EObjectT.PERF_INTERVIEW, EventGroup.PAY_PERF);
        //系统与知识库
        map.put(F2EObjectT.KNOW, EventGroup.SYSTEM_KB);
        map.put(F2EObjectT.KNOW_VERSION, EventGroup.SYSTEM_KB);
        map.put(F2EObjectT.TYPE, EventGroup.SYSTEM_KB);
        map.put(F2EObjectT.TAG, EventGroup.SYSTEM_KB);
        map.put(F2EObjectT.FILE, EventGroup.SYSTEM_KB);
        map.put(F2EObjectT.PERMISSION, EventGroup.SYSTEM_KB);
        map.put(F2EObjectT.LLM_CLIENT, EventGroup.SYSTEM_KB);
        map.put(F2EObjectT.AI, EventGroup.SYSTEM_KB);
        map.put(F2EObjectT.FORM_VERSION, EventGroup.SYSTEM_KB);
        map.put(F2EObjectT.SCHEDULED_TASK, EventGroup.SYSTEM_KB);
        map.put(F2EObjectT.ERROR, EventGroup.SYSTEM_KB);
        map.put(F2EObjectT.SKC_OBJ, EventGroup.SYSTEM_KB);
        map.put(F2EObjectT.SYSTEM, EventGroup.SYSTEM_KB);
        //审批与待办
        map.put(F2EObjectT.FLOW_INSTANCE, EventGroup.APPROVAL);
        map.put(F2EObjectT.FLOW_TASK, EventGroup.APPROVAL);//v0.18.0 任务预警（WARN/DUE）
        GROUPS = Collections.unmodifiableMap(map);
    }

    private EventObjectGroups() {
    }

    /**
     * 获取对象所属分组，未登记返回 null
     */
    public static EventGroup groupOf(F2EObjectT objectType) {
        return GROUPS.get(objectType);
    }
}
