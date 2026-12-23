package org.farm2.main.cecurity.dto;

import lombok.Data;

/**
 * 当前用户自助修改个人信息入参：仅允许修改头像。
 * 姓名属企业主数据，员工不得自行修改（后端不再接收 name）。
 */
@Data
public class UserInfoDto {
    private String photoid;
}
