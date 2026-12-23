package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 目标标签
 *
 * @author farm2-perf
 */
@Data
@NoArgsConstructor
public class PerfTtagDto {

    private String id;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String tagkey;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 128, message = "{farm2.validate.template.size}")
    private String name;

    @Size(min = 0, max = 16, message = "{farm2.validate.template.size}")
    private String color;

    @Size(min = 0, max = 2, message = "{farm2.validate.template.size}")
    private String state;

    @Size(min = 0, max = 512, message = "{farm2.validate.template.size}")
    private String note;

    /** 排序号（位次制，作用域=全表）：≥1 目标位次，0/缺省排末尾 */
    private Integer sortcode;
}
