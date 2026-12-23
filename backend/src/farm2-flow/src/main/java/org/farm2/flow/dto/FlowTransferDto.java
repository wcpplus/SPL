package org.farm2.flow.dto;

import lombok.Data;

/**
 * 转交待办入参。
 *
 * @author SPL
 */
@Data
public class FlowTransferDto {
    /** 任务 ID flow_task.ID */
    private String taskid;
    /** 受让人登录名 */
    private String targetUserKey;
    /** 可选备注 */
    private String comment;
}
