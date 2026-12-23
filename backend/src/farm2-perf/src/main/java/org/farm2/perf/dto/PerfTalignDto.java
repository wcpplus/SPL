package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 目标对齐关系
 *
 * @author farm2-perf
 */
@Data
@NoArgsConstructor
public class PerfTalignDto {

    private String id;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String srcid;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String dstid;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 2, message = "{farm2.validate.template.size}")
    private String aligntype;
}
