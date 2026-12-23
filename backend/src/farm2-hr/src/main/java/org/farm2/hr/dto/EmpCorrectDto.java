package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 任职记录纠错入参（旧记录 STATE='0' 作废 + 按本 DTO 重开一条正确记录）
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class EmpCorrectDto {

    /** 要纠错的任职记录 ID */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String id;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String positionid;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 8, max = 8, message = "{farm2.validate.template.size}")
    private String startdate;

    /** 结束日 yyyyMMdd，在职填 NONE */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 8, message = "{farm2.validate.template.size}")
    private String enddate;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 2, message = "{farm2.validate.template.size}")
    private String changetype;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
}
