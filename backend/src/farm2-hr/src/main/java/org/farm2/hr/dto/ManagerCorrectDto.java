package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 汇报关系纠错入参（旧记录 STATE='0' 作废 + 按本 DTO 重开一条正确记录）
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class ManagerCorrectDto {

    /** 要纠错的汇报关系记录 ID */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String id;

    /** 新直属上级 loginname，无上级填 NONE */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String managerkey;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 8, max = 8, message = "{farm2.validate.template.size}")
    private String startdate;

    /** 结束日 yyyyMMdd，在任填 NONE */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 8, message = "{farm2.validate.template.size}")
    private String enddate;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
}
