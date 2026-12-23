package org.farm2.flow.dto;

import lombok.Data;

import java.util.List;

/**
 * 流程定义批量设置分类入参
 *
 * @author SPL
 */
@Data
public class FlowDefineSetCategoryDto {
    private List<String> ids;
    /** 目标分类 flow_category.ID；NONE=移到未分类 */
    private String categoryid;
}
