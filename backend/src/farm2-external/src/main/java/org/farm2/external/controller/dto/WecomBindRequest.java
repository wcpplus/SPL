package org.farm2.external.controller.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 外部账号绑本地账号请求
 * <p>
 * 用于 {@code POST /api/wecom/external-user/bind}（v0.4.1 N-3）。
 *
 * @author wecom-integration 2026-08-29
 */
@Data
public class WecomBindRequest {

    /** LOCAL_OUTER 主键 ID */
    @NotBlank(message = "外部账号 ID 不能为空")
    private String outerId;

    /** LOCAL_USER.LOGINNAME（v0.4.1 ADR D4：LOGINNAME 关联） */
    @NotBlank(message = "登录名不能为空")
    private String loginname;
}
