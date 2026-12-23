package org.farm2.flow.dto;

import lombok.Data;

/**
 * 流程定义复制入参（底本=源定义草稿优先、无草稿取当前发布；副本仅含未发布草稿）
 *
 * @author SPL
 */
@Data
public class FlowDefineCopyDto {
    /** 源流程定义 ID */
    private String id;
    /** 新流程名称 */
    private String name;
    /** 新流程标识（大写标识符，全局唯一，创建后不可改） */
    private String flowkey;
    /** 目标分类 flow_category.ID（NONE=未分类；空=继承源流程分类） */
    private String categoryid;
}
