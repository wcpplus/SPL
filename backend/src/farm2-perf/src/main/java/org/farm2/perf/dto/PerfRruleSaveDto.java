package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 结果运用规则 新建/编辑统一入参（P2-F7）。
 *
 * @author farm2-perf
 */
@Data
public class PerfRruleSaveDto {

    /** 所属项目（新建必填，编辑锁定） */
    @Size(max = 32)
    private String projectid;
    /** 等次 key（项目等级 key 或 EXEMPT） */
    @NotBlank
    @Size(max = 16)
    private String grade;
    /** 触发类型：1 当次、2 连续 N 次、3 累计 N 次 */
    @NotBlank
    @Size(max = 2)
    private String triggertype;
    /** 触发次数（类型 2/3 必填≥1；类型 1 不传，服务端归一 NULL） */
    private Integer trignum;
    /** 动作=系统事件身份串 对象.动作（如 SYSTEM.NOTIFY） */
    @NotBlank
    @Size(max = 32)
    private String actiontype;
    /** 事件静态参数字面量 JSON 串（全选填；可空=无参数） */
    private String parasjson;
    /** 目标位次（仅编辑，FarmSortUtils） */
    private Integer sortcode;
}
