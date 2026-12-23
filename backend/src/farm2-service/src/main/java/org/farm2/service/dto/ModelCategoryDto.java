package org.farm2.service.dto;

import lombok.Data;

import java.util.List;

@Data
public class ModelCategoryDto {
    private String id;
    private String name;
    private List<CategoryTagsDto> categorys;
}
