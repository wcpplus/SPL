package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 选项型值(11)的单个选项：超集兼容 farm2-form 11 类型原生 [{label,value}]（多 score 键，表单渲染忽略）。
 * value 自动 opt_+短码且锁定；score=默认档分，可空（档分映射 P2 挂接层可覆盖）。
 *
 * @author farm2-perf
 */
@Data
public class PerfOptionItem {
    /** 选项显示名（必填，同值内不重；与前端 maxlength/契约 maxLength 对齐兜底） */
    @NotBlank
    @Size(max = 32)
    private String label;
    /** 选项存值（opt_+8 位小写短码，同值内唯一，P2 档分映射/快照按此锚定） */
    @NotBlank
    @Size(max = 32)
    private String value;
    /** 默认档分 decimal(18,4)，可空=挂接时再配 */
    private BigDecimal score;
}
