package org.farm2.flow.dto;

import lombok.Data;

import java.util.List;

/**
 * 实例管理·追加指派入参（当前节点增加执行人，原执行人保留）。
 *
 * @author SPL
 */
@Data
public class FlowAppendAssigneeDto {
    /** 源待办任务 ID（定位实例与当前节点） */
    private String taskid;
    /** 追加的执行人登录名集合 */
    private List<String> userkeys;
}
