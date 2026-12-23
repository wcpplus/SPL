package org.farm2.service.dto.lms;

import lombok.Data;

@Data
public class CourseSearchDto {
    private String catgoryId;
    private String word;
    private String tagkey;
    private int page;
}
