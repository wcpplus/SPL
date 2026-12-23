package org.farm2.flow.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 业务类型选项（POST /api/flowdefine/portaltypes 返回元素；UI 标签"业务类型"）。
 * 清单来自 flow_biztype 动态分组表（管理员可在流程管理【业务分组定义】中维护），
 * 按分组排序号升序；含禁用分组——编辑窗对存量已选值回显需要候选在位（禁用项不可新选）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FlowPortalTypeOptionDto {
    /** 存储值（落库 PORTALTYPES，小写 key） */
    private String key;
    /** 显示名称 */
    private String name;
    /** 1启用（可新选）、0禁用（仅回显存量已选值） */
    private String state;
}
