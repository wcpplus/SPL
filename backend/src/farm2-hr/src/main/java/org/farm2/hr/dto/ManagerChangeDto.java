package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 变更直属上级入参（旧汇报记录填 ENDDATE + 插入新记录）
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class ManagerChangeDto {

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String userkey;

    /** 新直属上级 loginname，无上级填 NONE（留空按 NONE 处理） */
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String managerkey;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 8, max = 8, message = "{farm2.validate.template.size}")
    private String startdate;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
}
