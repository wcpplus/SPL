package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 职级
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class HrJobLevelDto {

    private String id;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 128, message = "{farm2.validate.template.size}")
    private String name;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String code;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String seriesid;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String gradeid;

    private Integer sortcode;

    private String state;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
}
