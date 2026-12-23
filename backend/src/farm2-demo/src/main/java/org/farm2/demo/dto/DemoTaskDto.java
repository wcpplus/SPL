package org.farm2.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 演示任务（单表维护规范验证样例）
 *
 * @author farm2-demo
 */
@Data
@NoArgsConstructor
public class DemoTaskDto {

    private String id;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 256, message = "{farm2.validate.template.size}")
    private String title;

    @Size(min = 0, max = 2, message = "{farm2.validate.template.size}")
    private String type;

    private String content;

    @Size(min = 0, max = 8, message = "{farm2.validate.template.size}")
    private String plandate;

    private String state;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;
}
