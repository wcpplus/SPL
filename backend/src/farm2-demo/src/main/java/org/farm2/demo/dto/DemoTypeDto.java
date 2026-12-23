package org.farm2.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 演示分类（单表维护规范树形样例）
 *
 * @author farm2-demo
 */
@Data
@NoArgsConstructor
public class DemoTypeDto {

    private String id;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String name;

    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String code;

    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String parentid;

    private Integer sortcode;

    @Size(min = 0, max = 2, message = "{farm2.validate.template.size}")
    private String state;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
}
