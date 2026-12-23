package org.farm2.flow.dto;

import lombok.Data;

import java.util.List;

/**
 * 执行人规则测试请求（设计器「执行人测试」弹窗；脱离流程实例，直接喂显式入参解析）。
 *
 * @author SPL
 */
@Data
public class FlowAssigneeTestDto {
    /** 执行人规则：MANAGER/USER/ROLE/POSITION/STARTER/DUTY_UPORG */
    private String rule;
    /** USER=登录名集合 / ROLE=角色 KEYID 集合 / POSITION=hr_position.ID 集合 */
    private List<String> assigneeKeys;
    /** DUTY_UPORG 的目标职务 ID */
    private String dutyid;
    /** 模拟发起人登录名（STARTER 结果 / 相对规则默认锚点） */
    private String starterKey;
    /** 基准人员登录名（与 anchorPositionCode 互斥） */
    private String anchorUserKey;
    /** 基准岗位编码（与 anchorUserKey 互斥） */
    private String anchorPositionCode;
}
