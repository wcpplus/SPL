package org.farm2.flow.dto;

import lombok.Data;

import java.util.Map;

/**
 * 办理完成入参。
 *
 * @author SPL
 */
@Data
public class FlowTaskCompleteDto {
    /** 任务 ID flow_task.ID */
    private String taskid;
    /** 所点办理按钮 value（节点 actions 之一） */
    private String actionValue;
    /** 节点表单数据（key=FIELDKEY；只读字段提交值服务端忽略） */
    private Map<String, Object> formData;
}
