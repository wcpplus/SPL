package org.farm2.service.tools.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 导出过程中声明的一条外部引用（由编排服务统一做满足性分析，导出器不自行决策）。
 * kind：DICT_ENTITY(字典实体KEYID) / ROLE(角色表ID) / POSITION(岗位ID) / ORG(机构ID)
 *      / USER_LOGIN(用户登录名) / DUTY(职务ID) / AI_CLIENT(模型客户端ID) / MENU(菜单actions ID)
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class SeedRef {
    private String kind;
    private String refId;
    /** 人类可读标签（如"流程X的办理人角色"） */
    private String label;
}
