package org.farm2.perf.dto.package_dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 方案导入确认入参（与文件一同 multipart 提交）。
 * PROKEY 冲突时由用户改新值后重新提交，服务端再做一次硬校验防绕过。
 *
 * @author farm2-perf
 */
@Data
public class PerfPackageImportDto {

    /** 新项目名称 */
    @NotBlank
    @Size(max = 256)
    private String name;

    /** 新项目标识，全局唯一，后端走与新建同尺子的格式校验与撞码拦截 */
    @NotBlank
    @Size(max = 64)
    private String prokey;

    /** 项目分类 ID，空/NONE=未分类（分类树路径匹配在导入器内不做自动建节点） */
    private String categoryid;
}
