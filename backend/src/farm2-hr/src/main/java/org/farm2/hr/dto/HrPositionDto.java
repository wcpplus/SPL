package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 岗位（GRADEID 为派生字段，不接受表单提交，保存时由 LEVELID 反查强制写入）
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class HrPositionDto {

    private String id;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String name;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String code;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String orgid;

    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String seriesid;

    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String levelid;

    /** 派生字段：提交时忽略（保存时由 LEVELID 反查强制覆盖），仅详情回显 */
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String gradeid;

    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String dutyid;

    private Integer headcount;

    private Integer sortcode;

    private String state;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
}
