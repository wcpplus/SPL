package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * "今日 HR 待办"一个分组（业务分组动态渲染 + 其他流程兜底组 + 合同到期组）。
 * 流程分组由 flow_biztype 启用行按排序号驱动，图标/副标题/级别均取分组表。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalTodoGroupDto {

    /** 组标识：流程组=业务分组标识大写（如 ONBOARD）；OTHER/CONTRACT_EXPIRE/PERF 为固定兜底组 */
    private String group;
    /** 分组标题 */
    private String title;
    /** FLOW=流程在途申请单；CONTRACT=合同到期（单位"项"）；PERF=绩效考核周期（单位"个"，P6-4 第二刀） */
    private String kind;
    /** 待处理数 */
    private int count;
    /** 展示级别 URGENT/IMPORTANT/NORMAL（流程组取分组表级别列；无优先级数据模型） */
    private String priority;
    /** 深链（流程组进实例中心按业务类型预选；合同组进台账多档位+在职状态预选） */
    private String deepLink;
    /** 业务分组标识（仅 FLOW 动态分组有值；门户原地弹窗直接用，免前端组名反查；OTHER/CONTRACT 组为 null） */
    private String portalType;
    /** 分组图标（EP 组件名 PascalCase，取分组表；null=前端兜底图标） */
    private String icon;
    /** 分组描述（取分组表，门户卡片副标题；null=前端兜底文案） */
    private String note;
}
