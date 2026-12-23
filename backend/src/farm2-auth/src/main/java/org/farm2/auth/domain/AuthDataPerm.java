package org.farm2.auth.domain;

import lombok.Data;

/**
 * 数据级授权信息（通用资源ACL）。
 * 由 farm2-know 的 SKC_PERMISSION 抽取而来：appid+appmodel 多态引用业务资源，
 * objkey+objmodel 多态引用授权主体（用户/角色），permmodel 为业务自定义的权限模型值。
 *
 * @author cbtg自动生成  2025-5-8 12:40:57
 */
@Data
public class AuthDataPerm {
    private String id;
    private String ctime;
    private String cuserkey;
    private String state;
    private String note;
    private String appid;
    private String apptitle;
    private String appmodel;
    private String permmodel;
    private String objkey;
    private String objmodel;
}
