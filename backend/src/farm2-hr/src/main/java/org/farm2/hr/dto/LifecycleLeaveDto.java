package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 离职/退休办理入参
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class LifecycleLeaveDto {

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String userkey;

    /** 离职类型：3离职、4退休 */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 1, max = 1, message = "{farm2.validate.template.size}")
    private String event;

    /** 离职日期 yyyyMMdd（同时作为任职/汇报关系结束日） */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 8, max = 8, message = "{farm2.validate.template.size}")
    private String eventdate;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
}
