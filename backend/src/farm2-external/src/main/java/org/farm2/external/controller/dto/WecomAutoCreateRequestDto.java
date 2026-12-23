package org.farm2.external.controller.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * v0.4.3 L：批量自动创建本地账号请求
 * <p>
 * 入参：待处理的 LOCAL_OUTER 主键 ID 列表（来自前端 multipleSelection）。
 * <p>
 * v0.4.3 M 起作为<b>外部账号批量操作通用请求体</b>复用（结构同为 outerIds，未改名避免连锁改动）：
 * {@code POST /api/externaluser/auto-create}（L）、{@code /batch-disable-user}、
 * {@code /batch-delete-user}、{@code /batch-unbind}（M）。
 *
 * @author wecom-integration 2026-08-30
 */
@Data
public class WecomAutoCreateRequestDto {

    /** LOCAL_OUTER 主键 ID 列表（来自前端的 multipleSelection） */
    @NotEmpty(message = "外部账号 ID 列表不能为空")
    private List<String> outerIds;
}
