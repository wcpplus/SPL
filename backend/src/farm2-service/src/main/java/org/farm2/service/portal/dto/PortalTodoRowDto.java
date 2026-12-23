package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 门户全员待办一行（行维度=去重流程实例；或签/会签同一实例的多条任务在 SQL 层聚合为一行，
 * 与待办组徽章 COUNT(DISTINCT INSTANCEID) 同口径）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalTodoRowDto {

    /** 当前登录用户在该实例的可办任务 id（canHandle=true 时非空），供门户原地唤办理弹窗 */
    private String myTaskId;
    private String instanceId;
    private String title;
    private String flowName;
    /** 业务类型中文名（入职审批/转正审批/离职办理） */
    private String groupName;
    private String starterName;
    /** 该实例当前待办的最早到达时间 yyyyMMddHHmmss */
    private String arriveTime;
    /** 当前待办办理人姓名聚合（或签/会签多人，去重保序） */
    private List<String> assigneeNames;
    /** 展示级别随分组固定：onboard URGENT / regular IMPORTANT / leave NORMAL */
    private String priority;
    /** 当前登录用户是否该实例待办办理人之一（任一任务 ASSIGNEEKEY 命中），否则前端不显示“办理” */
    private Boolean canHandle;
}
