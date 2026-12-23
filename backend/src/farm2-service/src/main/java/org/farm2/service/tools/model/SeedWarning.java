package org.farm2.service.tools.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 导出警示（preview 展示 + SQL 头部警告清单） */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class SeedWarning {
    /** 级别：BLOCK 阻断（唯一键碰撞等）/ WARN 环境引用与改版（岗位/登录名/职务/AI/悬挂菜单/种子改版）/ INFO 提示 */
    private String level;
    /** 引用类型：POSITION/USER_LOGIN/DUTY/AI_CLIENT/MENU/KEY_COLLISION/SEED_REVISION/CASCADE_ROLE/CASCADE_DICT 等 */
    private String refType;
    private String refId;
    private String message;
}
