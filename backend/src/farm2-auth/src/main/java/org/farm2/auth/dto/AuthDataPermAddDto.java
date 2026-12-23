package org.farm2.auth.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 数据级授权-批量授权入参。
 * objkey 支持逗号分隔多主体；树递归（同步子/父节点）由业务适配层展开后逐条调用，
 * 通用核心不感知资源树。
 */
@Data
@NoArgsConstructor
public class AuthDataPermAddDto {
    private String appid;
    private String apptitle;
    private String appmodel;
    private String permmodel;
    private String objkey;
    private String objmodel;
}
