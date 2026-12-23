package org.farm2.external.controller.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.farm2.external.enums.ExternalSource;

/**
 * 同步请求（带 source 字段）
 * <p>
 * 用于 {@code POST /api/wecom/sync/orgs} 与 {@code POST /api/wecom/sync/users}。
 *
 * @author wecom-integration 2026-08-29
 */
@Data
public class WecomSourceRequest {

    @NotNull(message = "外部系统类型不能为空")
    private ExternalSource source;
}
