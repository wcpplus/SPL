package org.farm2.flow.dto;

import lombok.Data;

import java.util.List;

/**
 * 实例管理批量操作入参（批量停止/批量删除）。
 *
 * @author SPL
 */
@Data
public class FlowInstanceBatchDto {
    /** 实例 ID 集合 */
    private List<String> ids;
}
