package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 定岗/调岗入参（assign 与 transfer 共用）
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class EmpAssignDto {

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String userkey;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String positionid;

    /** 新任职生效日 yyyyMMdd；旧记录结束日由后端自动置为生效日前一天 */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 8, max = 8, message = "{farm2.validate.template.size}")
    private String startdate;

    /** 变动类型：1入职、2调岗、3兼职调整、4晋升/降级、9初始化 */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 2, message = "{farm2.validate.template.size}")
    private String changetype;

    /** 直属上级（可空；员工无有效汇报记录时生效，空则按机构负责人推导，推导落空填 NONE） */
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String managerkey;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;

    /** 超编二次确认："1"=已知晓目标岗在岗数已达编制仍继续（软门控，不硬拦；工作流办理由后端自动置位） */
    @Size(min = 0, max = 2, message = "{farm2.validate.template.size}")
    private String headcountConfirmed;

    /** 超编原因（headcountConfirmed="1" 时必填，随任职备注留痕） */
    @Size(min = 0, max = 200, message = "{farm2.validate.template.size}")
    private String headcountReason;
}
