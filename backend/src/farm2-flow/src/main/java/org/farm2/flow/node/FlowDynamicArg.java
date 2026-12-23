package org.farm2.flow.node;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 动态字段映射的引擎解析结果（{@link FlowBizActionContext#getDynamicArgs()} 的元素）。
 *
 * <p>引擎已完成：source 变量取值、按目标字段类型的形态归约（多值字段为 List）、
 * 空值过滤；handler 直接消费，不接触流程上下文 env。
 *
 * @author SPL
 */
@Data
@AllArgsConstructor
public class FlowDynamicArg {
    /** 目标字段 fieldkey */
    private String target;
    /** 解析后的值：多值字段(附件/多选)=List&lt;String&gt;；标量字段=String */
    private Object value;
    /** 写入模式 OVERWRITE / APPEND */
    private String mode;
}
