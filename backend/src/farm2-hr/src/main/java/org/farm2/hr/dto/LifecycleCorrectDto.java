package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 生命周期记录纠错入参（只改生命周期台账本身，不级联调整任职/汇报日期）
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class LifecycleCorrectDto {

    /** 要纠错的生命周期记录 ID */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String id;

    /** 纠正后的事件：1入职、2转正、3离职、4退休 */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 1, max = 1, message = "{farm2.validate.template.size}")
    private String event;

    /** 纠正后的事件日期 yyyyMMdd */
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 8, max = 8, message = "{farm2.validate.template.size}")
    private String eventdate;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
}
