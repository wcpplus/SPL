package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 转正办理入参
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class LifecycleRegularizeDto {

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String userkey;

    /** 转正日期 yyyyMMdd */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 8, max = 8, message = "{farm2.validate.template.size}")
    private String eventdate;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
}
