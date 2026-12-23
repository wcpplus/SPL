package org.farm2.hr.domain;

import lombok.Data;

/**
 * 岗位-默认角色映射（定岗/调岗时自动补齐默认角色；一期只增不收）
 * 对应表 hr_position_role。
 *
 * @author farm2-hr
 */
@Data
public class HrPositionRole {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String positionid;
    private String roleid;
}
