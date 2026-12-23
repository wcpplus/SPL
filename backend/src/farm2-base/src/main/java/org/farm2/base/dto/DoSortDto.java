package org.farm2.base.dto;

import lombok.Data;

@Data
public class DoSortDto {
    private String id;//当前排序节点
    private String parentId;//父节点（如果有）分类排序
    private String position;//位置（如果有）推荐阅读排序
    private Integer sort;//指定位置
}
