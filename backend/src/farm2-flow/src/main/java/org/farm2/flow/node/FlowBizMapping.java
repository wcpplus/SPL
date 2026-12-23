package org.farm2.flow.node;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * 业务动作动态字段映射（节点 PARAS.dynamicMappings 的元素）。
 *
 * <p>一条映射=「把流程上下文变量 source 的值，写入目标 schema 的 target 字段」；
 * source 留空=未绑定，该字段不写入。
 *
 * @author SPL
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class FlowBizMapping {
    /** 目标字段 fieldkey（须在动作声明的 dynamicSchema 字段清单内） */
    private String target;
    /** 来源：流程上下文变量 key（点号路径；空=未绑定，运行时跳过本行） */
    private String source;
    /** 写入模式：OVERWRITE 覆盖（默认）/ APPEND 追加（仅多值字段：附件/多选） */
    private String mode;
    /** 绑定的 source 运行时为空时是否中止实例：true=abort；空/false=跳过该字段 */
    private Boolean abortOnEmpty;
}
