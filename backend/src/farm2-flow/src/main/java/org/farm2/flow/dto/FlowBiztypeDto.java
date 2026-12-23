package org.farm2.flow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 流程业务分组
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class FlowBiztypeDto {

    private String id;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 128, message = "{farm2.validate.template.size}")
    private String name;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String typekey;

    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String icon;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 16, message = "{farm2.validate.template.size}")
    private String plevel;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;

    /** 响应展示用（1系统保留/0自建）；新增由后端强制置 0 */
    private String issys;

    private String state;

    private Integer sortcode;
}
