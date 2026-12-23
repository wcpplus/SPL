package org.farm2.flow.dto;

import lombok.Data;

import java.util.List;

/**
 * 流程定义批量启用/停用入参
 *
 * @author SPL
 */
@Data
public class FlowDefineStateDto {
    private List<String> ids;
    /** 目标状态：1启用、0停用 */
    private String state;
}
