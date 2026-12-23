package org.farm2.luser.dto.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ApiOrgDto {
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String code;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 64, message = "{farm2.validate.template.size}")
    private String name;
    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String parentCode;
}
