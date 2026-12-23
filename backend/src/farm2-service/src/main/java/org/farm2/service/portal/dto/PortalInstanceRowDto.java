package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 门户在途实例一行（去重实例，与待办组徽章计数同源同值）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalInstanceRowDto {

    private String instanceId;
    private String title;
    private String flowName;
    private String starterName;
    /** 固定"运行中"（端点只列 STATE=1 实例） */
    private String stateName;
    /** 当前节点名（版本快照图翻译，缺图退化为节点 id） */
    private String currentNode;
    /** 发起时间 yyyyMMddHHmmss */
    private String startTime;
    /** 该实例当前一个待办任务 id，供行内办理 */
    private String currentTaskId;
    /** 当前登录人是否为该实例任一在途待办办理人：true 才允许显示"办理" */
    private Boolean canHandle;
    /** 当前登录人在该实例的可办任务 id（canHandle=true 时非空），办理只用它，不用 currentTaskId */
    private String myTaskId;
}
