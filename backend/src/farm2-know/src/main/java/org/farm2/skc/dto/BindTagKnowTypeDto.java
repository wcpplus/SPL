package org.farm2.skc.dto;

import lombok.Data;

/**
 * 封装标签知识分类绑定
 */
@Data
public class BindTagKnowTypeDto {
    private String tagkey;
    private String typeid;
    private String knowid;
}
