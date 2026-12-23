package org.farm2.hr.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 岗位默认角色配置入参（角色 KEYID 列表，后端解析为 ROLEID 落 hr_position_role）
 *
 * @author farm2-hr
 */
@Data
@NoArgsConstructor
public class PositionRolesDto {

    private List<String> roleKeyids;
}
