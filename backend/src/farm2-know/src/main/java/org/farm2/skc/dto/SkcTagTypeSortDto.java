package org.farm2.skc.dto;

import lombok.Data;

/**
 * 修改分类排序
 */
@Data
public class SkcTagTypeSortDto {
    private String id;
    private Boolean isUpSort;
    private String tagKey;
}
