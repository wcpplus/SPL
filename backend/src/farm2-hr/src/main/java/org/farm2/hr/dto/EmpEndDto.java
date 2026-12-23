package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 结束任职/离职入参
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class EmpEndDto {

    /** 要结束的任职记录 ID */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String id;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 8, max = 8, message = "{farm2.validate.template.size}")
    private String enddate;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
}
