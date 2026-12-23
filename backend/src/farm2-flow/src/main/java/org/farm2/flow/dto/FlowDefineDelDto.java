package org.farm2.flow.dto;

import lombok.Data;

import java.util.List;

/**
 * 流程定义批量删除入参
 *
 * @author SPL
 */
@Data
public class FlowDefineDelDto {
    private List<String> ids;
}
