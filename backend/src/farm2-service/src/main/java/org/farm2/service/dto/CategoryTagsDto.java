package org.farm2.service.dto;

import lombok.Data;
import org.farm2.skc.dto.web.TagMinDto;

import java.util.List;

@Data
public class CategoryTagsDto {
    private String categoryId;
    private String categoryName;
    private List<TagMinDto> tags;
    private List<TagMinDto> chooseTags;
    private String chooseTagids;
}
