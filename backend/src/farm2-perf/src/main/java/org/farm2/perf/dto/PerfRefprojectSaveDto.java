package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 引用项目行 新建/编辑统一入参（P2-F3.5 骨架）。
 *
 * @author farm2-perf
 */
@Data
public class PerfRefprojectSaveDto {

    /** 所属引用组（新建必填，编辑锁定） */
    @Size(max = 32)
    private String groupid;
    /** 被引用项目 ID（新建必填；只引项目根组总分，不可引自己，防环） */
    @NotBlank
    @Size(max = 32)
    private String refprojectid;
    /** 多实例聚合：avg/sum/last/max/min */
    @NotBlank
    private String instaggr;
    /** 实例缺失：skip/zero/block */
    @NotBlank
    private String missingpolicy;
    /** 权重（%，本行汇入引用组的权重），引用组 CHILDAGGR=weighted_sum 时生效 */
    private BigDecimal weight;
    /** 目标位次（仅编辑，FarmSortUtils） */
    private Integer sortcode;
}
