package org.farm2.flow.dto;

import lombok.Data;

/**
 * 实例管理单 id 入参（停止/删除实例）。
 *
 * @author SPL
 */
@Data
public class FlowInstanceIdDto {
    /** 实例 ID */
    private String id;
}
