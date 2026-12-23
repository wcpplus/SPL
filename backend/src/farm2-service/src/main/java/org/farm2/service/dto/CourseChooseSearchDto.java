package org.farm2.service.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import org.farm2.skc.dto.web.TagMinDto;
import org.farm2.skc.enums.FarmPermModelEnum;

import java.util.List;

@Data
public class CourseChooseSearchDto {
    private Integer page;
    private String word;
    private List<TagMinDto> tags;
    private List<String> catgorys;
    private String model;//KNOW_DOC/FILE\
    private String state;
    private FarmPermModelEnum permModel;
}
