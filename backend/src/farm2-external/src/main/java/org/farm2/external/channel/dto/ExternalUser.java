package org.farm2.external.channel.dto;

import lombok.Data;

/**
 * 外部系统用户数据模型（Channel 层）
 * <p>
 * 表示一个外部系统（如企微）的用户，与 SKC 的 {@code LocalOuter} 1:1 映射。
 * 字段命名遵循企微 Open API 习惯（小写英文），方便后续从企微 JSON 直接反序列化。
 *
 * @author wecom-integration 2026-08-29
 */
@Data
public class ExternalUser {
    /** 外部系统用户 ID（企微 userid / 钉钉 userid） */
    private String exuserid;
    /** 中文姓名 */
    private String name;
    /** 主部门外部 ID（v0.4.1 ADR D9：只存主部门） */
    private String exdeptid;
    /** 手机号 */
    private String mobile;
    /** 邮箱 */
    private String email;
    /** 职位 */
    private String position;
    /** 状态：1=激活 2=禁用 4=未激活（企微约定） */
    private String status;
}
