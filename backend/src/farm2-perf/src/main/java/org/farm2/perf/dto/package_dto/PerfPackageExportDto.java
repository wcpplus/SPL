package org.farm2.perf.dto.package_dto;

import lombok.Data;

/**
 * 方案导出确认入参（POST /{id}/export 请求体）。
 * <p>
 * 前端通用下载封装 downloadReport 以 JSON 请求体传参（同族导出端点均为 @RequestBody），
 * 故这里不用 @RequestParam；空体/缺字段时按 false 处理，默认不带试算测试数据。
 *
 * @author farm2-perf
 */
@Data
public class PerfPackageExportDto {

    /** 是否随包携带试算测试数据段（含被评人标签；导入后测试套统一未启用） */
    private Boolean includeTestData = false;
}
