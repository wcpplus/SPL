package org.farm2.llm.dto;

import lombok.Data;

/**
 * 封装用户模型
 */
@Data
public class UserAppkeyDto {
    private String loginName;//登录名
    private String appkey;//模型指令类型
}
