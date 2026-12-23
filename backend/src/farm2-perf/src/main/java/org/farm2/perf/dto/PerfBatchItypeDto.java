package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 批量设置指标分类入参（指标管理页「批量分类」）。
 * mode=APPEND 追加归属（原有分类保留，typeIds 至少 1 个）；
 * mode=REPLACE 替换归属（整体重写为 typeIds，空数组=清空全部归属）。
 *
 * @author farm2-perf
 */
@Data
public class PerfBatchItypeDto {
    /** 待处理指标 ID（去重在服务端） */
    @NotEmpty
    private List<String> ids;

    /** 目标分类 ID（REPLACE 模式允许空=清空归属；APPEND 模式空集合被服务端拒绝） */
    private List<String> typeIds;

    /** 批量模式白名单：APPEND / REPLACE（见 PerfIndicatorServiceInter 常量） */
    @NotBlank
    private String mode;
}
