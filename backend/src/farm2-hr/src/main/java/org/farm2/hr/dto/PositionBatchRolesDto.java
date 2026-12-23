package org.farm2.hr.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 批量设置岗位默认角色入参（多选岗位统一配置）。
 * mode=replace（默认）全量替换，空角色列表=批量清空；
 * mode=fill 增量追加，保留岗位现有默认角色，只插入缺失项（此时角色列表不允许为空）。
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class PositionBatchRolesDto {

    /** 待设置岗位 ID 列表 */
    @NotEmpty(message = "岗位ID列表不能为空")
    private List<String> positionIds;

    /** 角色 KEYID 列表（后端解析为 ROLEID） */
    private List<String> roleKeyids;

    /** 设置模式：replace=清理后添加（默认）/ fill=增量添加；与 roles/sync 命名一致 */
    private String mode;
}
