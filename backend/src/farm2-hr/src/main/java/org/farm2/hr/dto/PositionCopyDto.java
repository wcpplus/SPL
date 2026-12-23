package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 岗位批量复制入参（源岗位 ID 列表 + 目标机构）
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class PositionCopyDto {

    @NotEmpty(message = "岗位ID列表不能为空")
    private List<String> ids;

    @NotBlank(message = "{farm2.validate.template.notnull}")
    @Size(min = 0, max = 32, message = "{farm2.validate.template.size}")
    private String orgid;
}
