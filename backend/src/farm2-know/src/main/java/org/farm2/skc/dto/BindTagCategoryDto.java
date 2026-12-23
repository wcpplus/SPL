package org.farm2.skc.dto;

import lombok.Data;

import java.util.List;

/**
 * 封装标签类别绑定
 */
@Data
public class BindTagCategoryDto {
    private List<String> tagids;
    private String categoryId;
}
