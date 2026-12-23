package org.farm2.hr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 批量同步岗位默认角色到在岗用户入参（多选岗位按用户聚合：同一用户取所属选中岗位默认角色并集）
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class PositionSyncRolesDto {

    /** 待同步岗位 ID 列表 */
    @NotEmpty(message = "岗位ID列表不能为空")
    private List<String> positionIds;

    /** replace=清空用户全部角色后写入默认角色并集；fill=只补缺不清多 */
    @NotBlank(message = "同步模式不能为空")
    private String mode;

    /** true=只计算同步计划不执行（前端预览用） */
    private boolean dryRun;
}
